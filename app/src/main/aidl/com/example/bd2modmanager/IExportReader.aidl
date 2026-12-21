package com.example.bd2modmanager;

// Short blocks keep open files in the app process that owns them.
interface IExportReader {
    byte[] nextBlock();
}
