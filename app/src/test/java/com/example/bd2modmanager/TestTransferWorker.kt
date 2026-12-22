package com.example.bd2modmanager

internal abstract class TestTransferWorker : ITransferWorker.Stub() {
    override fun snapshot(path: String, previous: String, sink: ICacheSink): String =
        error("This action should never start a recovery scan")
}
