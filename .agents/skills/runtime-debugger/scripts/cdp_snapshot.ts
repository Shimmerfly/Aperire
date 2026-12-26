#!/usr/bin/env bun
/**
 * Single-shot headless CDP evaluation script for Aperire.
 * Connects to WebView DevTools via adb forward, executes an expression,
 * prints the JSON result, cleans up the forwarded port, and exits.
 *
 * Features:
 * - Executes arbitrary JavaScript expression (sync or async with await)
 * - Supports expression via CLI argument or standard input (stdin)
 * - Auto-detects Aperire WebView target
 * - Auto-waits for Promises (`awaitPromise: true`)
 * - Formats and surfaces runtime exceptions cleanly
 * - Safe port forwarding cleanup on exit/signal
 *
 * Usage:
 *   bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts "<js_expression>"
 *   echo "document.title" | bun .agents/skills/runtime-debugger/scripts/cdp_snapshot.ts
 */

import { execSync } from 'child_process';

const DEFAULT_EXPRESSION = `JSON.stringify({
  location: window.location.href,
  title: document.title,
  bodyPreview: document.body?.innerHTML?.slice(0, 300),
  stages: Array.from(document.querySelectorAll("[data-chapter-index]")).map(el => ({
    index: el.getAttribute("data-chapter-index"),
    preview: el.innerHTML?.slice(0, 150)
  }))
})`;

const FORWARD_PORT = Number(process.env.CDP_PORT) || 9225;

function resolveAppPid(): string {
  const preferred = process.env.APP_PACKAGE?.trim();
  const candidates = preferred
    ? [preferred]
    : ['com.dollchestra.aperire.debug', 'com.dollchestra.aperire.nightly', 'com.dollchestra.aperire'];
  for (const pkg of candidates) {
    const out = execSync(`adb shell pidof ${pkg}`, { encoding: 'utf-8' }).trim();
    const first = out.split(/\s+/)[0];
    if (first) return first;
  }
  return '';
}

const cleanup = () => {
  try {
    execSync(`adb forward --remove tcp:${FORWARD_PORT}`, { stdio: 'ignore' });
  } catch {}
};

process.on('SIGINT', () => { cleanup(); process.exit(1); });
process.on('SIGTERM', () => { cleanup(); process.exit(1); });

async function getExpression(): Promise<string> {
  if (process.argv[2]) {
    return process.argv[2];
  }
  // If no CLI argument, check if stdin is piped
  if (!process.stdin.isTTY) {
    const chunks: Buffer[] = [];
    for await (const chunk of process.stdin) {
      chunks.push(typeof chunk === 'string' ? Buffer.from(chunk) : chunk);
    }
    const piped = Buffer.concat(chunks).toString('utf-8').trim();
    if (piped) return piped;
  }
  return DEFAULT_EXPRESSION;
}

async function run() {
  const expression = await getExpression();

  try {
    const pid = resolveAppPid();
    if (!pid) {
      console.error('Error: Aperire process not found on connected device (tried .debug, .nightly, and release package IDs; set APP_PACKAGE to override).');
      process.exit(1);
    }

    // Ensure clean state before forward
    cleanup();
    execSync(`adb forward tcp:${FORWARD_PORT} localabstract:webview_devtools_remote_${pid}`, { stdio: 'ignore' });

    const res = await fetch(`http://localhost:${FORWARD_PORT}/json`);
    if (!res.ok) {
      console.error(`Error: Failed to fetch DevTools targets: ${res.statusText}`);
      cleanup();
      process.exit(1);
    }

    const targets = await res.json() as Array<{
      id?: string;
      title?: string;
      type?: string;
      url?: string;
      webSocketDebuggerUrl?: string;
    }>;

    // Prioritize reader page target
    const pageTarget = targets.find(t => t.type === 'page' && t.webSocketDebuggerUrl && (
      t.url?.includes('reader.aperire.local') ||
      t.url?.includes('aperire')
    )) || targets.find(t => t.type === 'page' && t.webSocketDebuggerUrl) || targets[0];

    if (!pageTarget?.webSocketDebuggerUrl) {
      console.error('Error: No active WebView page target found in DevTools.');
      cleanup();
      process.exit(1);
    }

    const ws = new WebSocket(pageTarget.webSocketDebuggerUrl);

    const timeout = setTimeout(() => {
      console.error('Error: CDP evaluation timed out after 7000ms.');
      ws.close();
      cleanup();
      process.exit(1);
    }, 7000);

    ws.onopen = () => {
      ws.send(JSON.stringify({
        id: 1,
        method: 'Runtime.evaluate',
        params: {
          expression: expression,
          returnByValue: true,
          awaitPromise: true, // Auto-resolve async IIFEs and promises
          generatePreview: true
        }
      }));
    };

    ws.onmessage = (event) => {
      clearTimeout(timeout);
      try {
        const data = JSON.parse(event.data.toString());
        if (data.id === 1) {
          if (data.result?.exceptionDetails) {
            const ex = data.result.exceptionDetails;
            const desc = ex.exception?.description || ex.text || 'Unknown runtime error';
            console.error(`[CDP Runtime Error] line ${ex.lineNumber || 0}: ${desc}`);
            ws.close();
            cleanup();
            process.exit(1);
          }

          const evalResult = data.result?.result?.value ?? data.result?.result?.description ?? data.result;
          console.log(typeof evalResult === 'string' ? evalResult : JSON.stringify(evalResult, null, 2));
          ws.close();
          cleanup();
          process.exit(0);
        }
      } catch (err) {
        console.error('Error parsing CDP response:', err);
        cleanup();
        process.exit(1);
      }
    };

    ws.onerror = (err) => {
      clearTimeout(timeout);
      console.error('WebSocket error:', err);
      cleanup();
      process.exit(1);
    };
  } catch (err: any) {
    console.error('CDP snapshot execution failed:', err.message || err);
    cleanup();
    process.exit(1);
  }
}

run();
