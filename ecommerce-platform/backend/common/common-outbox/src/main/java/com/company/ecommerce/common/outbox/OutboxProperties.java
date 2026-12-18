package com.company.ecommerce.common.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration under {@code app.outbox}. */
@ConfigurationProperties(prefix = "app.outbox")
public class OutboxProperties {

    private final Relay relay = new Relay();
    private final Cleanup cleanup = new Cleanup();

    public Relay getRelay() {
        return relay;
    }

    public Cleanup getCleanup() {
        return cleanup;
    }

    public static class Relay {
        /** Disable on instances that must not publish (for example in some tests). */
        private boolean enabled = true;
        private int batchSize = 100;
        private long sendTimeoutMs = 10_000;
        /** Only the instance holding this PostgreSQL advisory lock publishes, which keeps per-aggregate order. */
        private long advisoryLockKey = 72_001L;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }

        public long getSendTimeoutMs() {
            return sendTimeoutMs;
        }

        public void setSendTimeoutMs(long sendTimeoutMs) {
            this.sendTimeoutMs = sendTimeoutMs;
        }

        public long getAdvisoryLockKey() {
            return advisoryLockKey;
        }

        public void setAdvisoryLockKey(long advisoryLockKey) {
            this.advisoryLockKey = advisoryLockKey;
        }
    }

    public static class Cleanup {
        private int retentionDays = 3;

        public int getRetentionDays() {
            return retentionDays;
        }

        public void setRetentionDays(int retentionDays) {
            this.retentionDays = retentionDays;
        }
    }
}
