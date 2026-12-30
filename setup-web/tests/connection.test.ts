import { describe, expect, it } from "vitest";
import {
  blankSnapshot,
  canSave,
  canTestSmbServer,
  connectionPlaceholder,
  isConfigured,
  isHttpPort,
  isValidJellyfinUrl,
  jellyfinLoginBody,
  normalizeJellyfinUrl,
  normalizeSnapshot,
  resolveMainSystem,
  saveBody,
  setupTokenFromHash,
  smbTestBody,
  validJellyfin,
  validSmbServer,
  type ConnectionSource,
  type JellyfinSettings,
  type SmbServer,
} from "../src/connection";

const source = (
  id: ConnectionSource["id"],
  host: string,
  port: string,
  httpPort?: string,
): ConnectionSource => ({ id, label: id, host, port, httpPort });

describe("connection form behavior", () => {
  it("preserves and saves TIF without a network source", () => {
    const snapshot = normalizeSnapshot({ ...blankSnapshot(), mainSystem: "TIF" });
    expect(snapshot.mainSystem).toBe("TIF");
    expect(canSave(snapshot.sources, snapshot.mainSystem)).toBe(true);
    expect(saveBody(snapshot).mainSystem).toBe("TIF");
    snapshot.sources[0].host = "tv.local";
    expect(resolveMainSystem(snapshot.sources, snapshot.mainSystem)).toBe("TIF");
  });
  it("always starts with all four source cards and expected ports", () => {
    expect(blankSnapshot().sources.map(({ id, port }) => [id, port])).toEqual([
      ["KONOMITV", "7000"],
      ["EDCB", "4510"],
      ["EPGSTATION", "8888"],
      ["MIRAKURUN_ONLY", "40772"],
    ]);
  });
  it("uses a reusable setup secret only from a URL fragment", () => {
    expect(setupTokenFromHash("#a-secret")).toBe("a-secret");
    expect(setupTokenFromHash("a-secret")).toBe("");
    expect(setupTokenFromHash("")).toBe("");
  });
  it("normalizes the full editable settings schema without returning existing secrets", () => {
    const snapshot = normalizeSnapshot({
      sources: [{ id: "KONOMITV", host: "192.168.1.5", port: 7000 }],
      mainSystem: "KONOMITV",
      preferredSource: "EDCB",
      edcbRecordPlayMethod: "API",
      headerProfiles: { profiles: [{ id: "p", name: "Access", headers: [{ name: "X-Key", value: null, valueConfigured: true }] }], assignments: {} },
      smbServers: [
        {
          id: "nas",
          name: "NAS",
          ip: "192.168.1.2",
          port: 445,
          user: "u",
          passwordConfigured: true,
        },
      ],
      account: { userName: "huggy" },
    });
    expect(snapshot.sources).toHaveLength(4);
    expect(snapshot.preferredSource).toBe("EDCB");
    expect(snapshot.headerProfiles.profiles[0].headers[0].value).toBeNull();
    expect(snapshot.smbServers[0].password).toBeNull();
    expect(snapshot.account.userName).toBe("huggy");
  });
  it("rejects exact placeholder and preserves EDCB secure HTTP port validation", () => {
    expect(
      isConfigured(source("KONOMITV", connectionPlaceholder, "7000")),
    ).toBe(false);
    expect(
      isConfigured(
        source("KONOMITV", "https://192-168-1-20.local.konomi.tv", "7000"),
      ),
    ).toBe(true);
    expect(isHttpPort("5511s")).toBe(true);
    expect(
      canSave([source("EDCB", "edcb.local", "4510", "70000s")], "EDCB"),
    ).toBe(false);
  });
  it("auto-selects the only configured source and preserves explicit secret clears", () => {
    const snapshot = blankSnapshot();
    snapshot.sources[0].host = "tv.local";
    snapshot.smbServers.push({
      id: "nas",
      name: "NAS",
      ip: "nas.local",
      port: "445",
      user: "u",
      password: "",
      passwordConfigured: true,
    });
    expect(resolveMainSystem(snapshot.sources, "EDCB")).toBe("KONOMITV");
    expect(saveBody(snapshot)).toMatchObject({
      mainSystem: "KONOMITV",
      smbServers: [{ password: "" }],
    });
  });
  it("does not include account or setup credentials in the save body", () => {
    const body = saveBody(blankSnapshot());
    expect(JSON.stringify(body)).not.toContain("account");
    expect(JSON.stringify(body)).not.toContain("Setup-Token");
  });
  it("validates SMB servers and builds test payloads without leaking null passwords", () => {
    const base: SmbServer = {
      id: "nas-1",
      name: "",
      ip: "192.168.1.50/Recorded",
      port: "445",
      user: "alice",
      password: null,
      passwordConfigured: true,
    };
    expect(canTestSmbServer(base)).toBe(true);
    expect(validSmbServer(base)).toBe(false);
    expect(canTestSmbServer({ ...base, ip: "192.168.1.50 /Recorded" })).toBe(false);
    expect(canTestSmbServer({ ...base, port: "0" })).toBe(false);
    expect(smbTestBody(base)).toEqual({
      id: "nas-1",
      ip: "192.168.1.50/Recorded",
      port: "445",
      user: "alice",
    });
    expect(smbTestBody({ ...base, password: "" })).toEqual({
      id: "nas-1",
      ip: "192.168.1.50/Recorded",
      port: "445",
      user: "alice",
      password: "",
    });
  });
  it("validates Jellyfin URL, allows Jellyfin-only save when logged in, and builds login body", () => {
    expect(isValidJellyfinUrl("http://192.168.1.10:8096")).toBe(true);
    expect(isValidJellyfinUrl("jf.example.com")).toBe(true);
    expect(isValidJellyfinUrl("http://bad host.local")).toBe(false);
    expect(normalizeJellyfinUrl("192.168.1.10:8096/")).toBe("http://192.168.1.10:8096");
    expect(normalizeJellyfinUrl("jf.example.com/")).toBe("https://jf.example.com");

    const normalized = normalizeSnapshot({
      jellyfin: {
        enabled: true,
        url: "https://jf.example.com",
        username: "alice",
        tokenConfigured: true,
      },
    });
    expect(normalized.jellyfin).toEqual({
      enabled: true,
      url: "https://jf.example.com",
      username: "alice",
      password: null,
      apiToken: null,
      tokenConfigured: true,
    });
    expect(validJellyfin(normalized.jellyfin)).toBe(true);
    expect(canSave(normalized.sources, null, normalized.jellyfin)).toBe(true);

    const urlOnly: JellyfinSettings = {
      enabled: false,
      url: "http://192.168.1.10:8096",
      username: "",
      password: null,
      apiToken: null,
      tokenConfigured: false,
    };
    expect(validJellyfin(urlOnly)).toBe(true);
    expect(validJellyfin({ ...urlOnly, url: "" })).toBe(true);
    expect(validJellyfin({ ...urlOnly, url: "http://bad host.local" })).toBe(false);
    expect(canSave(normalized.sources, null, urlOnly)).toBe(false);
    expect(
      jellyfinLoginBody("192.168.1.10:8096", "bob", "", {
        profiles: [],
        assignments: {},
      }),
    ).toEqual({
      url: "192.168.1.10:8096",
      username: "bob",
      password: "",
      headerProfiles: { profiles: [], assignments: {} },
    });
  });
  it("preserves SMB sharing metadata through normalizeSnapshot and saveBody", () => {
    const snapshot = normalizeSnapshot({
      smbServers: [
        {
          id: "shared-nas",
          name: "Shared NAS",
          ip: "192.168.1.10",
          port: 445,
          user: "u",
          passwordConfigured: true,
          isShared: true,
          ownerProfileId: "default",
        },
        {
          id: "private-nas",
          name: "Private NAS",
          ip: "192.168.1.20",
          port: 445,
          user: "u2",
          passwordConfigured: false,
          isShared: false,
          ownerProfileId: "profile-2",
        },
        {
          id: "legacy-nas",
          name: "Legacy NAS",
          ip: "192.168.1.30",
          port: 445,
          user: "",
          passwordConfigured: false,
        },
      ],
    });
    expect(snapshot.smbServers[0]).toMatchObject({
      isShared: true,
      ownerProfileId: "default",
    });
    expect(snapshot.smbServers[1]).toMatchObject({
      isShared: false,
      ownerProfileId: "profile-2",
    });
    expect(snapshot.smbServers[2]).toMatchObject({
      isShared: null,
      ownerProfileId: null,
    });

    const body = saveBody(snapshot);
    expect(body.smbServers[0]).toMatchObject({
      id: "shared-nas",
      isShared: true,
      ownerProfileId: "default",
    });
    expect(body.smbServers[1]).toMatchObject({
      id: "private-nas",
      isShared: false,
      ownerProfileId: "profile-2",
    });
    expect(body.smbServers[2]).not.toHaveProperty("isShared");
    expect(body.smbServers[2]).not.toHaveProperty("ownerProfileId");
  });
});
