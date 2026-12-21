package com.example.bd2modmanager;
import com.example.bd2modmanager.IExportReader;

interface IFileService {
    String copyBundle(IExportReader reader, String relativePath, long expectedBytes, String expectedDigest) = 0;
    String checkAccess() = 1;
    String inspect(String relativePath, long expectedBytes, String expectedDigest) = 2;
    // Shizuku lifecycle transaction 16777115.
    void destroy() = 16777114;
}
