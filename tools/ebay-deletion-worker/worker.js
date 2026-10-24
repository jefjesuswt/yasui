// Endpoint de Marketplace Account Deletion de eBay (Cloudflare Worker).
// La app no guarda datos de usuarios de eBay: valida el challenge y
// acusa recibo de las notificaciones sin almacenar nada.
// Variables (Settings > Variables and Secrets):
//   VERIFICATION_TOKEN  secreto, 32-80 caracteres [A-Za-z0-9_-]
//   ENDPOINT_URL        la URL exacta registrada en eBay
export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (req.method === "GET") {
      const code = url.searchParams.get("challenge_code");
      if (!code) return new Response("ok", { status: 200 });
      const endpoint = env.ENDPOINT_URL || url.origin + url.pathname;
      const data = new TextEncoder().encode(code + env.VERIFICATION_TOKEN + endpoint);
      const hash = await crypto.subtle.digest("SHA-256", data);
      const hex = [...new Uint8Array(hash)].map(b => b.toString(16).padStart(2, "0")).join("");
      return Response.json({ challengeResponse: hex });
    }
    if (req.method === "POST") {
      await req.text(); // Nada que borrar: se descarta.
      return new Response(null, { status: 204 });
    }
    return new Response("method not allowed", { status: 405 });
  },
};
