package io.flagship.core.bucketing;

/**
 * Strategy pattern: maps a user to a stable bucket in {@code [0, 100000)}. The server preview and
 * every client must use the same strategy, otherwise QA4 consistency breaks.
 */
public interface BucketingStrategy {
    int BUCKETS = 100_000;

    int bucket(String flagKey, String salt, String bucketingKey);
}
