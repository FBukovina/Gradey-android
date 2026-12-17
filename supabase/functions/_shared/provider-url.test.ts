import { test } from "node:test";
import {
  providerFetch,
  type ProviderTransport,
  providerURLsMatch,
  requireSafeProviderURL,
} from "./provider-url.ts";

test("provider URLs allow public HTTPS provider endpoints", () => {
  const values = [
    "https://demo.bakalari.cz/",
    "https://school.edupage.org/",
    "https://wss5.strava.cz/WSStravne5_15/WSStravne5.svc",
    "https://[2606:4700:4700::1111]/",
  ];

  for (const value of values) {
    if (requireSafeProviderURL(value) !== value) {
      throw new Error(`Expected unchanged safe URL: ${value}`);
    }
  }
});

test("provider URLs reject unsafe schemes and network targets", () => {
  const values = [
    "http://school.example.com/",
    "https://localhost/",
    "https://127.0.0.1/",
    "https://10.0.0.1/",
    "https://169.254.169.254/",
    "https://[::1]/",
    "https://[fd00::1]/",
    "https://user:password@example.com/",
    "https://example.com/?redirect=internal",
  ];

  for (const value of values) {
    let rejected = false;
    try {
      requireSafeProviderURL(value);
    } catch {
      rejected = true;
    }
    if (!rejected) throw new Error(`Expected unsafe URL rejection: ${value}`);
  }
});

test("provider URL matching normalizes only trailing slashes", () => {
  if (
    !providerURLsMatch(
      "https://school.example.com/application",
      "https://school.example.com/application/",
    )
  ) {
    throw new Error("Expected equivalent provider paths to match");
  }

  if (
    providerURLsMatch(
      "https://school.example.com/application-a/",
      "https://school.example.com/application-b/",
    )
  ) {
    throw new Error("Expected different provider paths not to match");
  }
});

test("providerFetch connects only to the address it checked (DNS rebinding)", async () => {
  // A rebinding resolver: public on the first lookup, private on every later one.
  let lookups = 0;
  const connected: string[] = [];
  const transport: ProviderTransport = {
    resolveDns(_hostname, type) {
      if (type === "AAAA") return Promise.reject(new Error("NotFound"));
      return Promise.resolve(lookups++ === 0 ? ["93.184.215.14"] : ["10.0.0.1"]);
    },
    connect(address, port, serverName) {
      connected.push(`${address} ${port} ${serverName}`);
      const data = new TextEncoder().encode("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok");
      let sent = false;
      return Promise.resolve({
        read(buffer: Uint8Array) {
          if (sent) return Promise.resolve(null);
          sent = true;
          buffer.set(data);
          return Promise.resolve(data.byteLength);
        },
        write: (bytes: Uint8Array) => Promise.resolve(bytes.byteLength),
        close() {},
      });
    },
  };

  const response = await providerFetch("https://school.example.com/api/3/marks", { redirect: "error" }, transport);
  if ((await response.text()) !== "ok") throw new Error("Expected body");
  if (connected.join() !== "93.184.215.14 443 school.example.com") {
    throw new Error(`Unexpected connection: ${connected.join()}`);
  }

  let rejected = false;
  try {
    await providerFetch("https://school.example.com/api/3/marks", {}, transport);
  } catch {
    rejected = true;
  }
  if (!rejected || connected.length !== 1) {
    throw new Error(`Connected to a rebound address: ${connected.join()}`);
  }
});
