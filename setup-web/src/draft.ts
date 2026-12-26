import {
  normalizeSnapshot,
  preferredSourceIds,
  sourceIds,
  type ConnectionSnapshot,
} from "./connection";

export const draftKey = "honorebi.connectionDraft.v1";

export function editableSettings(snapshot: ConnectionSnapshot) {
  return {
    sources: snapshot.sources.map(({ id, host, port, httpPort }) => ({
      id,
      host,
      port,
      httpPort,
    })),
    mainSystem: snapshot.mainSystem,
    preferredSource: snapshot.preferredSource,
    edcbRecordPlayMethod: snapshot.edcbRecordPlayMethod,
    trustLocalSelfSignedCerts: snapshot.trustLocalSelfSignedCerts,
    headerProfiles: JSON.parse(JSON.stringify(snapshot.headerProfiles)) as ConnectionSnapshot["headerProfiles"],
    smbServers: snapshot.smbServers.map(
      ({ id, name, ip, port, user, password, isShared, ownerProfileId }) => ({
        id,
        name,
        ip,
        port,
        user,
        password,
        isShared: isShared ?? null,
        ownerProfileId: ownerProfileId ?? null,
      }),
    ),
    jellyfin: {
      enabled: snapshot.jellyfin.enabled,
      url: snapshot.jellyfin.url,
      username: snapshot.jellyfin.username,
      password: snapshot.jellyfin.password,
      apiToken: snapshot.jellyfin.apiToken,
    },
  };
}

type Editable = ReturnType<typeof editableSettings>;
export type SettingsDraft = { version: 2; base: Editable; current: Editable };
export function createDraft(
  base: ConnectionSnapshot,
  current: ConnectionSnapshot,
): SettingsDraft {
  return {
    version: 2,
    base: editableSettings(base),
    current: editableSettings(current),
  };
}

/** Reapply edited fields only, retaining fresh server fields and password-presence flags. */
export function applyDraft(
  fresh: ConnectionSnapshot,
  value: unknown,
): ConnectionSnapshot {
  if (!value || typeof value !== "object") throw new Error("Invalid draft");
  const record = value as Partial<SettingsDraft> & Partial<Editable>;
  // A tab opened during the first implementation may have the original flat draft.
  const oldFlat = Array.isArray(record.sources);
  const current = oldFlat ? (record as Editable) : record.current;
  const base = oldFlat ? undefined : record.base;
  if (
    !current ||
    !Array.isArray(current.sources) ||
    !Array.isArray(current.smbServers)
  )
    throw new Error("Invalid draft");
  const result = normalizeSnapshot(fresh);
  const changed = (a: unknown, b: unknown) =>
    JSON.stringify(a) !== JSON.stringify(b);
  for (const source of result.sources) {
    const edited = current.sources.find((s) => s.id === source.id);
    const before = base?.sources.find((s) => s.id === source.id);
    for (const key of ["host", "port", "httpPort"] as const) {
      const next = edited?.[key];
      if (typeof next === "string" && changed(next, before?.[key]))
        source[key] = next;
    }
  }
  if (
    (current.mainSystem === null || current.mainSystem === "TIF" || sourceIds.includes(current.mainSystem)) &&
    changed(current.mainSystem, base?.mainSystem)
  )
    result.mainSystem = current.mainSystem;
  if (
    preferredSourceIds.includes(current.preferredSource) &&
    changed(current.preferredSource, base?.preferredSource)
  )
    result.preferredSource = current.preferredSource;
  if (
    ["DIRECT", "API"].includes(current.edcbRecordPlayMethod) &&
    changed(current.edcbRecordPlayMethod, base?.edcbRecordPlayMethod)
  )
    result.edcbRecordPlayMethod = current.edcbRecordPlayMethod;
  if (
    typeof current.trustLocalSelfSignedCerts === "boolean" &&
    changed(current.trustLocalSelfSignedCerts, base?.trustLocalSelfSignedCerts)
  )
    result.trustLocalSelfSignedCerts = current.trustLocalSelfSignedCerts;
  if (current.headerProfiles && changed(current.headerProfiles, base?.headerProfiles)) {
    result.headerProfiles = current.headerProfiles;
  }
  const beforeServers = base?.smbServers ?? [];
  const removed = beforeServers
    .filter((s) => !current.smbServers.some((item) => item.id === s.id))
    .map((s) => s.id);
  result.smbServers = result.smbServers.filter((s) => !removed.includes(s.id));
  for (const edited of current.smbServers) {
    if (typeof edited.id !== "string") continue;
    const before = beforeServers.find((s) => s.id === edited.id);
    let server = result.smbServers.find((s) => s.id === edited.id);
    if (!server) {
      // Do not resurrect an unchanged entry removed on the TV in the meantime.
      if (before && !changed(before, edited)) continue;
      server = {
        id: edited.id,
        name: "",
        ip: "",
        port: "445",
        user: "",
        password: null,
        passwordConfigured: false,
        isShared: null,
        ownerProfileId: null,
      };
      result.smbServers.push(server);
    }
    for (const key of ["name", "ip", "port", "user", "password"] as const) {
      const next = edited[key];
      if (
        (typeof next === "string" || (key === "password" && next === null)) &&
        changed(next, before?.[key])
      ) {
        if (key === "password") server.password = next;
        else if (typeof next === "string") server[key] = next;
      }
    }
    if (
      (typeof edited.isShared === "boolean" || edited.isShared === null) &&
      changed(edited.isShared, before?.isShared)
    ) {
      server.isShared = edited.isShared;
    }
    if (
      (typeof edited.ownerProfileId === "string" ||
        edited.ownerProfileId === null) &&
      changed(edited.ownerProfileId, before?.ownerProfileId)
    ) {
      server.ownerProfileId = edited.ownerProfileId;
    }
  }
  if (current.jellyfin) {
    if (
      typeof current.jellyfin.enabled === "boolean" &&
      changed(current.jellyfin.enabled, base?.jellyfin?.enabled)
    ) {
      result.jellyfin.enabled = current.jellyfin.enabled;
    }
    for (const key of ["url", "username", "password", "apiToken"] as const) {
      const next = current.jellyfin[key];
      if (
        (typeof next === "string" ||
          ((key === "password" || key === "apiToken") && next === null)) &&
        changed(next, base?.jellyfin?.[key])
      ) {
        if (key === "password") result.jellyfin.password = next;
        else if (key === "apiToken") result.jellyfin.apiToken = next;
        else if (typeof next === "string") result.jellyfin[key] = next;
      }
    }
  }
  return result;
}
