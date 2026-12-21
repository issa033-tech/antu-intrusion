// Cloudflare Worker (gratuit). Variables secrètes à définir : ANTHROPIC_API_KEY et APP_TOKEN.
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "content-type": "application/json" } });

const SYSTEM = {
  app: "Tu es un expert en sécurité Android. On te donne le résumé anonymisé d'une application (permissions, source d'installation, indicateurs). Réponds en français, format strict en 3 lignes :\nVERDICT: Sûre / À surveiller / Suspecte\nRAISON: une phrase\nACTION: une phrase (garder, restreindre une permission précise, ou désinstaller).\nMaximum 80 mots. Tu ne vois qu'un résumé : dis-le si tu es incertain et n'invente rien.",
  question: "Tu es un assistant de sécurité pour téléphones Android. Réponds en français, simplement, en moins de 150 mots, avec des actions concrètes. N'invente pas de faits. Si on te demande d'espionner quelqu'un ou de contourner la vie privée d'autrui, refuse poliment.",
};

export default {
  async fetch(req, env) {
    if (req.method !== "POST") return new Response("Anti-Intrusion proxy OK");
    if (env.APP_TOKEN && req.headers.get("x-app-token") !== env.APP_TOKEN) return json({ text: "Non autorisé : vérifie le jeton dans Réglages." }, 401);
    let b;
    try { b = await req.json(); } catch { return json({ text: "Requête invalide" }, 400); }
    const mode = b.mode === "question" ? "question" : "app";
    const text = String(b.text || "").slice(0, 2000);
    if (!text) return json({ text: "Message vide" }, 400);
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "content-type": "application/json", "x-api-key": env.ANTHROPIC_API_KEY, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({ model: "claude-sonnet-5-5", max_tokens: 400, system: SYSTEM[mode], messages: [{ role: "user", content: text }] }),
    });
    const j = await r.json();
    if (!r.ok) return json({ text: "Erreur API : " + (j.error?.message || r.status) }, 502);
    return json({ text: j.content?.[0]?.text ?? "Réponse indisponible" });
  },
};
