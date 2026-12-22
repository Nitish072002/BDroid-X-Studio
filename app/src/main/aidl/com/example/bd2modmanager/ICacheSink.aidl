package com.example.bd2modmanager;

// Private read-only comparison. Return false if the scan was cancelled.
interface ICacheSink {
    boolean receive(in byte[] bytes);
}
