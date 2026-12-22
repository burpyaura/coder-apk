package com.aissistant.app.execution;

/** Compile-time stub only. Not packaged in the APK. */
public final class FastUiDriver {
    public interface HttpTransport {}

    public static final class Config {
        public Config(String baseUrl, String model, String apiKey) {}
    }

    public static final class TestResult {
        public final boolean ok = false;
        public final String servedModel = "";
        public final long latencyMs = 0L;
        public final String error = "";
    }

    public static TestResult testConnection(Config config, HttpTransport transport) { return null; }
}
