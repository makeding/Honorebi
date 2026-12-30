export const sourceIds = ["KONOMITV", "EDCB", "EPGSTATION", "MIRAKURUN_ONLY"] as const;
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
export interface HeaderOverride { name: string; value: string | null; valueConfigured: boolean }
export interface HeaderProfile { id: string; name: string; headers: HeaderOverride[] }
export interface HeaderProfiles { profiles: HeaderProfile[]; assignments: Record<string, string> }
export function validHeaderProfiles(settings: HeaderProfiles): boolean {
  return settings.profiles.every((profile) => {
    const names = profile.headers.map((header) => header.name.toLowerCase());
    return profile.name.trim() !== "" && new Set(names).size === names.length && profile.headers.every((header) =>
      /^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/.test(header.name) &&
      (header.value !== null || header.valueConfigured) &&
      (header.value === null || /^[\x20-\x7e\t]*$/.test(header.value)),
    );
  });
}
export interface SmbServer {
  id: string;
  name: string;
  ip: string;
  port: string;
  user: string;
  password: string | null;
  passwordConfigured: boolean;
  isShared?: boolean | null;
  ownerProfileId?: string | null;
}
export interface SmbTestResult {
  ok: boolean;
  itemCount?: number | null;
  code?: string | null;
  message: string;
}
export interface JellyfinSettings {
  enabled: boolean;
  url: string;
  username: string;
  password: string | null;
  apiToken: string | null;
  tokenConfigured: boolean;
}
export interface JellyfinTestResult {
  ok: boolean;
  username?: string | null;
  code?: string | null;
  message: string;
}
export interface ConnectionSnapshot {
  sources: ConnectionSource[];
  mainSystem: MainSystem | null;
  preferredSource: PreferredSource;
  edcbRecordPlayMethod: PlayMethod;
  headerProfiles: HeaderProfiles;
  smbServers: SmbServer[];
  jellyfin: JellyfinSettings;
  account: { userName: string | null };
  trustLocalSelfSignedCerts: boolean;
}
type ConnectionResponse = Omit<
  Partial<ConnectionSnapshot>,
  "sources" | "smbServers" | "jellyfin" | "account"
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
  jellyfin?: Partial<JellyfinSettings>;
  account?: Partial<ConnectionSnapshot["account"]>;
};
export const defaults: Record<SourceId, Omit<ConnectionSource, "label">> = {
  KONOMITV: { id: "KONOMITV", host: "", port: "7000" },
  EDCB: { id: "EDCB", host: "", port: "4510", httpPort: "5510" },
  EPGSTATION: { id: "EPGSTATION", host: "", port: "8888" },
  MIRAKURUN_ONLY: { id: "MIRAKURUN_ONLY", host: "", port: "40772" },
};
export const labels: Record<SourceId, string> = {
  KONOMITV: "KonomiTV",
  EDCB: "EDCB",
  EPGSTATION: "EPGStation",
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
    headerProfiles: { profiles: [], assignments: {} },
    smbServers: [],
    jellyfin: {
      enabled: false,
      url: "",
      username: "",
      password: null,
      apiToken: null,
      tokenConfigured: false,
    },
    account: { userName: null },
    trustLocalSelfSignedCerts: false,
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
    headerProfiles: {
      profiles: (input.headerProfiles?.profiles ?? []).map((profile) => ({
        id: profile.id, name: profile.name,
        headers: profile.headers.map((header) => ({
          name: header.name, value: null, valueConfigured: header.valueConfigured === true,
        })),
      })),
      assignments: { ...(input.headerProfiles?.assignments ?? {}) },
    },
    smbServers: (input.smbServers ?? []).map((s) => ({
      id: typeof s.id === "string" ? s.id : "",
      name: typeof s.name === "string" ? s.name : "",
      ip: typeof s.ip === "string" ? s.ip : "",
      port: portString(s.port, "445"),
      user: typeof s.user === "string" ? s.user : "",
      password: null,
      passwordConfigured: s.passwordConfigured === true,
      isShared: typeof s.isShared === "boolean" ? s.isShared : null,
      ownerProfileId:
        typeof s.ownerProfileId === "string" ? s.ownerProfileId : null,
    })),
    jellyfin: {
      enabled: input.jellyfin?.enabled === true,
      url: typeof input.jellyfin?.url === "string" ? input.jellyfin.url : "",
      username:
        typeof input.jellyfin?.username === "string"
          ? input.jellyfin.username
          : "",
      password: null,
      apiToken: null,
      tokenConfigured: input.jellyfin?.tokenConfigured === true,
    },
    account: {
      userName:
        typeof input.account?.userName === "string"
          ? input.account.userName
          : null,
    },
    trustLocalSelfSignedCerts: input.trustLocalSelfSignedCerts === true,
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
export function normalizeJellyfinUrl(rawUrl: string): string {
  const trimmed = rawUrl.trim().replace(/\/+$/, "");
  if (trimmed === "" || /\s/.test(trimmed)) return "";
  const withScheme = /^https?:\/\//i.test(trimmed)
    ? trimmed
    : /^(\d{1,3}\.){3}\d{1,3}(:\d+)?(\/.*)?$/.test(trimmed) ||
        /^localhost/i.test(trimmed) ||
        trimmed.includes(":8096")
      ? `http://${trimmed}`
      : `https://${trimmed}`;
  try {
    const parsed = new URL(withScheme);
    if (
      (parsed.protocol !== "http:" && parsed.protocol !== "https:") ||
      parsed.hostname === ""
    ) {
      return "";
    }
    return parsed.toString().replace(/\/+$/, "");
  } catch {
    return "";
  }
}
export function isValidJellyfinUrl(rawUrl: string): boolean {
  return normalizeJellyfinUrl(rawUrl) !== "";
}
export function canTestJellyfin(j: JellyfinSettings): boolean {
  return (
    isValidJellyfinUrl(j.url) &&
    (j.tokenConfigured ||
      (j.apiToken !== null && j.apiToken.trim() !== "") ||
      j.username.trim() !== "")
  );
}
export function validJellyfin(j: JellyfinSettings): boolean {
  const rawUrl = j.url.trim();
  return rawUrl === "" || isValidJellyfinUrl(rawUrl);
}
export function jellyfinLoginBody(
  url: string,
  username: string,
  password: string,
  headerProfiles: HeaderProfiles,
) {
  return {
    url: url.trim(),
    username: username.trim(),
    password,
    headerProfiles,
  };
}
export function jellyfinTestBody(j: JellyfinSettings) {
  return {
    url: j.url.trim(),
    username: j.username.trim(),
    ...(j.password !== null ? { password: j.password } : {}),
    ...(j.apiToken !== null ? { apiToken: j.apiToken } : {}),
  };
}
export function canSave(
  sources: ConnectionSource[],
  selected: MainSystem | null,
  jellyfin?: JellyfinSettings,
): boolean {
  const hasMain = selected === "TIF" || sources.some(isConfigured);
  const jellyfinOk = jellyfin ? validJellyfin(jellyfin) : true;
  const jellyfinOnly = Boolean(
    jellyfin?.tokenConfigured && jellyfin.url.trim() !== "" && jellyfinOk,
  );
  return (
    ((hasMain && resolveMainSystem(sources, selected) !== null) ||
      jellyfinOnly) &&
    sources.every(validSource) &&
    jellyfinOk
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
    headerProfiles: s.headerProfiles,
    smbServers: s.smbServers.map(
      ({ id, name, ip, port, user, password, isShared, ownerProfileId }) => ({
        id,
        name: name.trim(),
        ip: ip.trim(),
        port: String(port),
        user: user.trim(),
        ...(password !== null ? { password } : {}),
        ...(typeof isShared === "boolean" ? { isShared } : {}),
        ...(typeof ownerProfileId === "string" && ownerProfileId !== ""
          ? { ownerProfileId }
          : {}),
      }),
    ),
    jellyfin: {
      enabled: s.jellyfin.enabled,
      url: s.jellyfin.url.trim(),
      username: s.jellyfin.username.trim(),
      ...(s.jellyfin.password !== null ? { password: s.jellyfin.password } : {}),
      ...(s.jellyfin.apiToken !== null ? { apiToken: s.jellyfin.apiToken } : {}),
    },
  };
}

