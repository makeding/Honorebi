package moe.huggy.honolink.ipc;

import android.os.ParcelFileDescriptor;

interface IHonoLink {
    int getApiVersion();
    boolean isAuthorized(String caller);
    ParcelFileDescriptor openChannel(String caller, IBinder owner, String label, int flags);
    void close(IBinder owner);
}
