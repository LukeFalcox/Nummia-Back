/**
 * Nummia — keep-alive da API no Render Free.
 *
 * O Render Free hiberna a API depois de ~15 min sem tráfego, e o cron do
 * GitHub Actions não é confiável (em 06/12/2026 rodou 2 vezes em 15 h em vez
 * de a cada 10 min). Este Worker da Cloudflare roda por Cron Trigger a cada
 * 5 min e chama o health check, mantendo a API acordada.
 *
 * Deploy: painel da Cloudflare > Workers & Pages > nummia-keep-alive
 * (ou `npx wrangler deploy` nesta pasta). Plano Workers Free basta.
 */
const HEALTH_URL = 'https://api.nummia.app.br/actuator/health'

async function ping() {
  const started = Date.now()
  try {
    const res = await fetch(HEALTH_URL, {
      headers: { 'User-Agent': 'nummia-keep-alive' },
      signal: AbortSignal.timeout(25_000),
    })
    const body = (await res.text()).slice(0, 200)
    return { status: res.status, ms: Date.now() - started, body }
  } catch (error) {
    return { status: 0, ms: Date.now() - started, body: String(error) }
  }
}

export default {
  async scheduled(_event, _env, ctx) {
    ctx.waitUntil(
      ping().then((result) => console.log('keep-alive', JSON.stringify(result))),
    )
  },
  // Abrir a URL do Worker mostra o resultado de um ping (útil para testar).
  async fetch() {
    return Response.json(await ping())
  },
}
