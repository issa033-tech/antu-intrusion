// Proxy minimal : la clé API reste ICI, jamais dans l'app. Node 18+ : ANTHROPIC_API_KEY=... node proxy.js
const http = require("http");
http.createServer(async (req, res) => {
  if (req.method !== "POST" || req.url !== "/analyse") { res.writeHead(404); return res.end(); }
  let body = ""; for await (const c of req) body += c;
  try {
    const { summary } = JSON.parse(body);
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "content-type": "application/json", "x-api-key": process.env.ANTHROPIC_API_KEY, "anthropic-version": "2023-06-01" },
      body: JSON.stringify({
        model: "claude-sonnet-5-5", max_tokens: 500,
        system: "Tu es un expert en sécurité mobile Android. À partir du résumé d'une application, dis en français simple si elle est suspecte, pourquoi, et quoi faire (garder, restreindre les permissions, désinstaller). Sois bref et honnête sur l'incertitude.",
        messages: [{ role: "user", content: String(summary).slice(0, 2000) }],
      }),
    });
    const j = await r.json();
    res.writeHead(200, { "content-type": "application/json" });
    res.end(JSON.stringify({ text: j.content?.[0]?.text ?? "Réponse indisponible" }));
  } catch (e) { res.writeHead(500); res.end(JSON.stringify({ text: "Erreur serveur" })); }
}).listen(3000);
