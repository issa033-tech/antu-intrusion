// Alternative Node (si tu préfères un serveur à toi) : ANTHROPIC_API_KEY=... APP_TOKEN=... node proxy.js
const http = require("http");
const SYSTEM = {
  app: "Tu es un expert en sécurité Android. Réponds en français en 3 lignes : VERDICT (Sûre / À surveiller / Suspecte), RAISON, ACTION. Max 80 mots. Dis si tu es incertain, n'invente rien.",
  question: "Tu es un assistant de sécurité Android. Réponds en français, simplement, en moins de 150 mots. Refuse d'aider à espionner autrui.",
};
http.createServer(async (req, res) => {
  const send = (s, o) => { res.writeHead(s, { "content-type": "application/json" }); res.end(JSON.stringify(o)); };
  if (req.method !== "POST") return send(200, { text: "ok" });
  if (process.env.APP_TOKEN && req.headers["x-app-token"] !== process.env.APP_TOKEN) return send(401, { text: "Non autorisé" });
  let body = ""; for await (const c of req) body += c;
  try {
    const b = JSON.parse(body);
    const mode = b.mode === "question" ? "question" : "app";
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "content-type": "application/json", "x-api-key": process.env.ANTHROPIC_API_KEY, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({ model: "claude-sonnet-5-5", max_tokens: 400, system: SYSTEM[mode], messages: [{ role: "user", content: String(b.text || "").slice(0, 2000) }] }),
    });
    const j = await r.json();
    send(r.ok ? 200 : 502, { text: j.content?.[0]?.text ?? ("Erreur API : " + (j.error?.message || r.status)) });
  } catch (e) { send(500, { text: "Erreur serveur" }); }
}).listen(process.env.PORT || 3000);
