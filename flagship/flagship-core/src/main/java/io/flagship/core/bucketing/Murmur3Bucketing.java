package io.flagship.core.bucketing;

import java.nio.charset.StandardCharsets;

/**
 * FR3: deterministic bucketing with MurmurHash3 (x86, 32-bit, seed 0) over
 * {@code flagKey + ":" + salt + ":" + userKey}. It depends only on its input, never on the JVM,
 * the instance or the time, so a user lands in the same bucket on every instance. Including the
 * flag key keeps rollouts of different flags independent.
 */
public final class Murmur3Bucketing implements BucketingStrategy {
    public static final Murmur3Bucketing INSTANCE = new Murmur3Bucketing();

    @Override
    public int bucket(String flagKey, String salt, String bucketingKey) {
        String input = flagKey + ':' + (salt == null ? "" : salt) + ':' + bucketingKey;
        int hash = murmur3_32(input.getBytes(StandardCharsets.UTF_8), 0);
        return (int) (Integer.toUnsignedLong(hash) % BUCKETS);
    }

    /** Reference MurmurHash3_x86_32. */
    public static int murmur3_32(byte[] data, int seed) {
        final int c1 = 0xcc9e2d51;
        final int c2 = 0x1b873593;
        int h1 = seed;
        int len = data.length;
        int roundedEnd = len & 0xfffffffc;
        for (int i = 0; i < roundedEnd; i += 4) {
            int k1 = (data[i] & 0xff) | ((data[i + 1] & 0xff) << 8) | ((data[i + 2] & 0xff) << 16) | (data[i + 3] << 24);
            k1 *= c1;
            k1 = Integer.rotateLeft(k1, 15);
            k1 *= c2;
            h1 ^= k1;
            h1 = Integer.rotateLeft(h1, 13);
            h1 = h1 * 5 + 0xe6546b64;
        }
        int k1 = 0;
        switch (len & 0x03) {
            case 3:
                k1 = (data[roundedEnd + 2] & 0xff) << 16;
                // fall through
            case 2:
                k1 |= (data[roundedEnd + 1] & 0xff) << 8;
                // fall through
            case 1:
                k1 |= (data[roundedEnd] & 0xff);
                k1 *= c1;
                k1 = Integer.rotateLeft(k1, 15);
                k1 *= c2;
                h1 ^= k1;
                break;
            default:
                break;
        }
        h1 ^= len;
        h1 ^= h1 >>> 16;
        h1 *= 0x85ebca6b;
        h1 ^= h1 >>> 13;
        h1 *= 0xc2b2ae35;
        h1 ^= h1 >>> 16;
        return h1;
    }
}
