package com.example.bd2modmanager;
import com.example.bd2modmanager.ICacheSink;

// Private worker running under Studio's UID in the :transfer process.
interface ITransferWorker {
    String checkAccess();
    String inspect(String path, long byteCount, String digest);
    String writeExport(String uri, String path, long byteCount, String digest);
    String snapshot(String path, String previous, ICacheSink sink);
}
