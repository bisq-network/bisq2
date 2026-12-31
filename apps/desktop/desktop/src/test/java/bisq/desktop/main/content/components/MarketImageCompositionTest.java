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

package bisq.desktop.main.content.components;

import bisq.desktop.testutil.JavaFxToolkitExtension;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.shape.Circle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(JavaFxToolkitExtension.class)
public class MarketImageCompositionTest {
    @Test
    void shouldCreateRegularPlaceholderForUnknownMarket() {
        Node node = MarketImageComposition.createMarketLogo("unknown");

        assertPlaceholder(node, 16, "fiat-code");
    }

    @Test
    void shouldCreateMenuPlaceholderForUnknownMarket() {
        Node node = MarketImageComposition.createMarketMenuLogo("unknown");

        assertPlaceholder(node, 11, "fiat-code-menu");
    }

    private void assertPlaceholder(Node node, double expectedRadius, String expectedStyleClass) {
        Label label = assertInstanceOf(Label.class, node);

        assertTrue(label.getStyleClass().contains(expectedStyleClass));

        Circle circle = assertInstanceOf(Circle.class, label.getGraphic());

        assertEquals(expectedRadius, circle.getRadius());
    }
}
