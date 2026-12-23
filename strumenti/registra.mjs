#!/usr/bin/env node
// Registra sulla Lavagna Condivisa cosa è stato fatto in una sessione di Claude Code.
// Uso: node registra.mjs "Cosa è stato fatto" [--progetto "Nome del progetto"]
// Si può copiare in qualsiasi progetto: non ha bisogno di altri file.
import { execFileSync, spawnSync } from 'node:child_process';

// Nelle sessioni online la rete passa da un intermediario, che Node usa solo se avviato così.
if (process.env.HTTPS_PROXY && !process.env.NODE_USE_ENV_PROXY) {
  const esito = spawnSync(process.execPath, process.argv.slice(1), { stdio: 'inherit', env: { ...process.env, NODE_USE_ENV_PROXY: '1' } });
  process.exit(esito.status ?? 1);
}

const INDIRIZZO = process.env.LAVAGNA_INDIRIZZO ?? 'https://lavagna-condivisa.i-nostri-progetti.workers.dev';

const argomenti = process.argv.slice(2);
const i = argomenti.indexOf('--progetto');
const progetto = i >= 0 ? argomenti.splice(i, 2)[1] : undefined;
const testo = argomenti.join(' ').trim();
if (!testo || (i >= 0 && !progetto)) {
  console.error('Uso: node registra.mjs "Cosa è stato fatto" [--progetto "Nome del progetto"]');
  process.exit(1);
}

// Senza --progetto, il progetto si riconosce dal repository GitHub della cartella.
let repository;
if (!progetto) {
  try {
    const origine = execFileSync('git', ['remote', 'get-url', 'origin'], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
    repository = origine.replace(/(\.git)?\/*$/, '').split(/[/:]/).slice(-2).join('/');
  } catch { /* cartella senza GitHub: il servizio risponderà con l'elenco dei progetti */ }
}

const intestazioni = { 'Content-Type': 'application/json' };
// Nelle sessioni online di Claude Code la chiave può aggiungerla l'ambiente (Network secrets).
if (process.env.LAVAGNA_CHIAVE) intestazioni.Authorization = `Bearer ${process.env.LAVAGNA_CHIAVE}`;

try {
  const risposta = await fetch(`${INDIRIZZO}/api/claude`, {
    method: 'POST', headers: intestazioni, body: JSON.stringify({ testo, progetto, repository }), signal: AbortSignal.timeout(20_000),
  });
  const esito = await risposta.json().catch(() => ({}));
  if (!risposta.ok) {
    console.error(`Non registrato: ${esito.errore ?? `errore ${risposta.status}`}`);
    if (esito.progetti) console.error(`Aggiungi --progetto con uno di questi nomi: ${esito.progetti.join(', ')}`);
    process.exitCode = 1;
  } else console.log(`Registrato in «${esito.progetto}».`);
} catch (e) {
  console.error(`Non registrato: la lavagna non risponde (${e.message}).`);
  process.exitCode = 1;
}
