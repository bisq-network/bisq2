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

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The read-only view of an observable map shows every change of the map, and its holder can not change the map through
 * it, also not through its key, value or entry sets or a map passed to an observer.
 */
class ReadOnlyObservableMapViewTest {
    private final ObservableHashMap<String, Integer> map = new ObservableHashMap<>();
    private final ReadOnlyObservableMap<String, Integer> view = map.asReadOnly();

    @Test
    void viewShowsTheChangesOfTheMap() {
        List<String> changes = new ArrayList<>();
        view.addObserver(() -> changes.add(view.toString()));

        map.put("a", 1);
        map.remove("a");
        map.put("b", 2);

        assertThat(view).containsOnly(Map.entry("b", 2));
        assertThat(view.get("b")).isEqualTo(2);
        assertThat(changes).hasSize(4);
    }

    @Test
    void viewCannotChangeTheMap() {
        map.put("a", 1);

        assertThatThrownBy(() -> view.put("b", 2)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.remove("a")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.putAll(Map.of("b", 2))).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(view::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.computeIfAbsent("b", key -> 2)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.merge("a", 1, Integer::sum)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.replaceAll((key, value) -> 0)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.keySet().remove("a")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.values().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> view.entrySet().iterator().next().setValue(2))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThat(map).containsOnly(Map.entry("a", 1));
    }

    @Test
    void observerOfTheViewCannotChangeTheMap() {
        map.put("a", 1);
        List<Throwable> failures = new ArrayList<>();
        view.addObserver(new HashMapObserver<>() {
            @Override
            public void put(String key, Integer value) {
            }

            @Override
            public void putAll(Map<? extends String, ? extends Integer> addedEntries) {
                try {
                    addedEntries.clear();
                } catch (UnsupportedOperationException e) {
                    failures.add(e);
                }
            }
        });

        Map<String, Integer> update = new HashMap<>(Map.of("b", 2));
        map.putAll(update);

        assertThat(failures).hasSize(2);
        assertThat(map).containsOnly(Map.entry("a", 1), Map.entry("b", 2));
        assertThat(update).containsOnly(Map.entry("b", 2));
    }

    @Test
    void viewEqualsAMapWithTheSameEntries() {
        map.put("a", 1);

        assertThat(view).isEqualTo(Map.of("a", 1));
        assertThat(view.hashCode()).isEqualTo(Map.of("a", 1).hashCode());
    }
}
