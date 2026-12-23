package emaki.jiuwu.craft.corelib.api.cache;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

/** Generic bounded cache contract; implementations may use any backing store. */
public interface CacheManager<K, V> {

    V get(K key);

    default V get(K key, java.util.function.Function<K, V> loader) {
        V present = get(key);
        if (present != null) {
            return present;
        }
        V computed = loader.apply(key);
        if (computed != null) {
            put(key, computed);
        }
        return computed;
    }

    void put(K key, V value);

    boolean containsKey(K key);

    V invalidate(K key);

    void clear();

    int size();

    Map<K, V> snapshot();

    static <K, V> CacheManager<K, V> create(int maxSize, long expireAfterAccessMillis) {
        return EmakiCoreLibApi.createCacheManager(maxSize, expireAfterAccessMillis);
    }
}
