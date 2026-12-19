import { ref, type Ref } from "vue";
import type { ConnectionSnapshot } from "./connection";

export function useServerDiscovery(snapshot: Ref<ConnectionSnapshot>, request: (path: string, method: "GET" | "POST", body?: unknown) => Promise<any>, onJellyfinUrlInput: () => void) {
type DiscoveredServer = { name: string; address: string; port: number };
const discoveryType = ref<"JELLYFIN" | "HONOMITV" | null>(null);
const discoveryPending = ref(false);
const discoveryResults = ref<DiscoveredServer[] | null>(null);
const discoveryError = ref("");
async function searchServers(type: "JELLYFIN" | "HONOMITV") {
  discoveryType.value = type;
  discoveryPending.value = true;
  discoveryResults.value = null;
  discoveryError.value = "";
  try {
    discoveryResults.value = await request(`/api/connections/discovery/${type}`, "GET");
  } catch (cause) {
    discoveryError.value = cause instanceof Error ? cause.message : String(cause);
  } finally {
    discoveryPending.value = false;
  }
}
function chooseServer(server: DiscoveredServer) {
  if (discoveryType.value === "JELLYFIN") {
    snapshot.value.jellyfin.url = server.address;
    onJellyfinUrlInput();
  } else {
    const source = snapshot.value.sources.find((entry) => entry.id === "KONOMITV")!;
    source.host = server.address;
    source.port = String(server.port);
  }
  discoveryResults.value = null;
}

return { discoveryType, discoveryPending, discoveryResults, discoveryError, searchServers, chooseServer };
}
