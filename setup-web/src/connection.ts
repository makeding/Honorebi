export const sourceIds = ["KONOMITV", "EDCB", "MIRAKURUN_ONLY"] as const;
export type SourceId = (typeof sourceIds)[number];
export type MainSystem = SourceId | "TIF";
export const preferredSourceIds = ["KONOMITV", "EDCB", "MIRAKURUN"] as const;
export type PreferredSource = (typeof preferredSourceIds)[number];
export type PlayMethod = "DIRECT" | "API";
export const connectionPlaceholder = "https://192-168-xxx-xxx.local.konomi.tv";
export interface ConnectionSource {
  id: SourceId;
  label: string;
  host: string;
  port: string;
  httpPort?: string;
}
export interface CloudflareAccess {
  clientId: string;
  clientSecret: string | null;
  secretConfigured: boolean;
}
export interface SmbServer {
  id: string;
  name: string;
  ip: string;
  port: string;
  user: string;
  password: string | null;
  passwordConfigured: boolean;
}
export interface SmbTestResult {
  ok: boolean;
  itemCount?: number | null;
  code?: string | null;
  message: string;
}
export interface ConnectionSnapshot {
  sources: ConnectionSource[];
  mainSystem: MainSystem | null;
  preferredSource: PreferredSource;
  edcbRecordPlayMethod: PlayMethod;
  cloudflareAccess: CloudflareAccess;
  smbServers: SmbServer[];
  account: { userName: string | null };
}
type ConnectionResponse = Omit<
  Partial<ConnectionSnapshot>,
  "sources" | "smbServers" | "cloudflareAccess" | "account"
> & {
  sources?: Array<
    Omit<Partial<ConnectionSource>, "port" | "httpPort"> & {
      port?: string | number | null;
      httpPort?: string | number | null;
    }
  >;
  smbServers?: Array<
    Omit<Partial<SmbServer>, "port"> & { port?: string | number | null }
  >;
  cloudflareAccess?: Partial<CloudflareAccess>;
  account?: Partial<ConnectionSnapshot["account"]>;
};
export const defaults: Record<SourceId, Omit<ConnectionSource, "label">> = {
  KONOMITV: { id: "KONOMITV", host: "", port: "7000" },
  EDCB: { id: "EDCB", host: "", port: "4510", httpPort: "5510" },
  MIRAKURUN_ONLY: { id: "MIRAKURUN_ONLY", host: "", port: "40772" },
};
export const labels: Record<SourceId, string> = {
  KONOMITV: "KonomiTV",
  EDCB: "EDCB",
  MIRAKURUN_ONLY: "Mirakurun",
};
export function setupTokenFromHash(hash: string): string {
  return hash.startsWith("#") ? hash.slice(1) : "";
}
function portString(
  value: string | number | null | undefined,
  fallback: string,
): string {
  return typeof value === "string" || typeof value === "number"
    ? String(value)
    : fallback;
}
export function blankSnapshot(): ConnectionSnapshot {
  return {
    sources: sourceIds.map((id) => ({ ...defaults[id], label: labels[id] })),
    mainSystem: null,
    preferredSource: "KONOMITV",
    edcbRecordPlayMethod: "DIRECT",
    cloudflareAccess: {
      clientId: "",
      clientSecret: null,
      secretConfigured: false,
    },
    smbServers: [],
    account: { userName: null },
  };
}
export function isPort(value: string): boolean {
  return /^\d+$/.test(value) && Number(value) >= 1 && Number(value) <= 65535;
}
export function isHttpPort(value: string): boolean {
  const m = /^(\d+)(s?)$/.exec(value);
  return m !== null && Number(m[1]) >= 1 && Number(m[1]) <= 65535;
}
export function isConfigured(source: ConnectionSource): boolean {
  return (
    source.host.trim() !== "" &&
    source.host.trim() !== connectionPlaceholder &&
    isPort(source.port)
  );
}
export function validSource(source: ConnectionSource): boolean {
  return (
    isPort(source.port) &&
    (source.id !== "EDCB" || isHttpPort(source.httpPort ?? "")) &&
    (source.host.trim() === "" || isConfigured(source))
  );
}
export function normalizeSnapshot(
  input: ConnectionResponse,
): ConnectionSnapshot {
  const byId = new Map(
    (input.sources ?? [])
      .filter((source) => sourceIds.includes(source.id as SourceId))
      .map((source) => [source.id as SourceId, source]),
  );
  return {
    sources: sourceIds.map((id) => {
      const saved = byId.get(id),
        base = defaults[id];
      return {
        ...base,
        id,
        label:
          typeof saved?.label === "string" && saved.label
            ? saved.label
            : labels[id],
        host: typeof saved?.host === "string" ? saved.host : base.host,
        port: portString(saved?.port, base.port),
        ...(id === "EDCB"
          ? { httpPort: portString(saved?.httpPort, base.httpPort ?? "") }
          : {}),
      };
    }),
    mainSystem: input.mainSystem === "TIF" || sourceIds.includes(input.mainSystem as SourceId)
      ? (input.mainSystem as MainSystem)
      : null,
    preferredSource: preferredSourceIds.includes(
      input.preferredSource as PreferredSource,
    )
      ? (input.preferredSource as PreferredSource)
      : "KONOMITV",
    edcbRecordPlayMethod:
      input.edcbRecordPlayMethod === "API" ? "API" : "DIRECT",
    cloudflareAccess: {
      clientId:
        typeof input.cloudflareAccess?.clientId === "string"
          ? input.cloudflareAccess.clientId
          : "",
      clientSecret: null,
      secretConfigured: input.cloudflareAccess?.secretConfigured === true,
    },
    smbServers: (input.smbServers ?? []).map((s) => ({
      id: typeof s.id === "string" ? s.id : "",
      name: typeof s.name === "string" ? s.name : "",
      ip: typeof s.ip === "string" ? s.ip : "",
      port: portString(s.port, "445"),
      user: typeof s.user === "string" ? s.user : "",
      password: null,
      passwordConfigured: s.passwordConfigured === true,
    })),
    account: {
      userName:
        typeof input.account?.userName === "string"
          ? input.account.userName
          : null,
    },
  };
}
export function resolveMainSystem(
  sources: ConnectionSource[],
  selected: MainSystem | null,
): MainSystem | null {
  if (selected === "TIF") return selected;
  const available = sources.filter(isConfigured).map((s) => s.id);
  if (available.length === 1) return available[0];
  return selected !== null && available.includes(selected)
    ? selected
    : (available[0] ?? null);
}
export function canSave(
  sources: ConnectionSource[],
  selected: MainSystem | null,
): boolean {
  return (
    (selected === "TIF" || sources.some(isConfigured)) &&
    resolveMainSystem(sources, selected) !== null &&
    sources.every(validSource)
  );
}
export function canTestSmbServer(s: SmbServer): boolean {
  const ip = s.ip.trim();
  return ip !== "" && !/\s/.test(ip) && isPort(s.port);
}
export function validSmbServer(s: SmbServer): boolean {
  return s.name.trim() !== "" && canTestSmbServer(s);
}
export function smbTestBody(s: SmbServer) {
  return {
    id: s.id,
    ip: s.ip.trim(),
    port: String(s.port.trim() || "445"),
    user: s.user.trim(),
    ...(s.password !== null ? { password: s.password } : {}),
  };
}
export function saveBody(s: ConnectionSnapshot) {
  return {
    sources: s.sources.map(({ id, host, port, httpPort }) => ({
      id,
      host: host.trim(),
      port: String(port),
      ...(id === "EDCB" ? { httpPort: String(httpPort ?? "") } : {}),
    })),
    mainSystem: resolveMainSystem(s.sources, s.mainSystem),
    preferredSource: s.preferredSource,
    edcbRecordPlayMethod: s.edcbRecordPlayMethod,
    cloudflareAccess: {
      clientId: s.cloudflareAccess.clientId.trim(),
      ...(s.cloudflareAccess.clientSecret !== null
        ? { clientSecret: s.cloudflareAccess.clientSecret }
        : {}),
    },
    smbServers: s.smbServers.map(({ id, name, ip, port, user, password }) => ({
      id,
      name: name.trim(),
      ip: ip.trim(),
      port: String(port),
      user: user.trim(),
      ...(password !== null ? { password } : {}),
    })),
  };
}

export function validAccess(access: CloudflareAccess): boolean {
  const id = access.clientId.replace(/\s/g, '')
  const secret = access.clientSecret?.replace(/\s/g, '')
  const hasSecret = secret === undefined ? access.secretConfigured : secret !== ''
  return (id !== '') === hasSecret && /^[\x21-\x7e]*$/.test(id + (secret ?? ''))
}
