/*
 * This file is part of Bisq.
 *
 * Bisq is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * Bisq is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Bisq. If not, see <http://www.gnu.org/licenses/>.
 */

package bisq.common.observable.map;

import bisq.common.observable.Pin;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * A view of an {@link ObservableHashMap} which shows all its changes but cannot change it. Every method which would
 * change the map throws an {@link UnsupportedOperationException}.
 */
final class ReadOnlyObservableMapView<K, V> implements ReadOnlyObservableMap<K, V> {
    private final ObservableHashMap<K, V> observableMap;
    private final Map<K, V> unmodifiableMap;

    ReadOnlyObservableMapView(ObservableHashMap<K, V> observableMap) {
        this.observableMap = observableMap;
        this.unmodifiableMap = observableMap.getUnmodifiableMap();
    }

    @Override
    public Map<K, V> getUnmodifiableMap() {
        return unmodifiableMap;
    }

    @Override
    public Pin addObserver(HashMapObserver<K, V> observer) {
        return observableMap.addObserver(new HashMapObserver<K, V>() {
            @Override
            public void put(K key, V value) {
                observer.put(key, value);
            }

            @Override
            public void putAll(Map<? extends K, ? extends V> map) {
                observer.putAll(Collections.unmodifiableMap(map));
            }

            @Override
            public void remove(Object key) {
                observer.remove(key);
            }

            @Override
            public void clear() {
                observer.clear();
            }
        });
    }

    @Override
    public Pin addObserver(Runnable observer) {
        return observableMap.addObserver(observer);
    }

    @Override
    public int size() {
        return unmodifiableMap.size();
    }

    @Override
    public boolean isEmpty() {
        return unmodifiableMap.isEmpty();
    }

    @Override
    public boolean containsKey(Object key) {
        return unmodifiableMap.containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return unmodifiableMap.containsValue(value);
    }

    @Override
    public V get(Object key) {
        return unmodifiableMap.get(key);
    }

    @NotNull
    @Override
    public Set<K> keySet() {
        return unmodifiableMap.keySet();
    }

    @NotNull
    @Override
    public Collection<V> values() {
        return unmodifiableMap.values();
    }

    @NotNull
    @Override
    public Set<Entry<K, V>> entrySet() {
        return unmodifiableMap.entrySet();
    }

    @Override
    public V put(K key, V value) {
        throw new UnsupportedOperationException();
    }

    @Override
    public V remove(Object key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void putAll(@NotNull Map<? extends K, ? extends V> map) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean equals(Object o) {
        return o == this || unmodifiableMap.equals(o);
    }

    @Override
    public int hashCode() {
        return unmodifiableMap.hashCode();
    }

    @Override
    public String toString() {
        return unmodifiableMap.toString();
    }
}
