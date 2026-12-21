package com.example.bd2modmanager;

// Private worker running under Studio's UID in the :transfer process.
interface ITransferWorker {
    String checkAccess();
    String inspect(String path, long byteCount, String digest);
    String writeExport(String uri, String path, long byteCount, String digest);
}
