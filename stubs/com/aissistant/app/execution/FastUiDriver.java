package com.aissistant.app.execution;

/** Compile-time stub only. Not packaged in the APK. */
public final class FastUiDriver {
    public interface HttpTransport {}

    public static final class Config {
        public Config(String baseUrl, String model, String apiKey) {}
    }

    public static final class TestResult {
        public boolean ok;
        public String servedModel;
        public long latencyMs;
        public String error;
    }

    public static TestResult testConnection(Config config, HttpTransport transport) { return null; }
}
