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

package bisq.desktop.common.standby;

import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.LineUnavailableException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SoundPlayerTest {
    @Test
    void unsupportedAudioFormatIsReportedAsUnavailableLine() {
        // No mixer supports 1000 channels, also on a machine without any audio device
        AudioFormat unsupported = new AudioFormat(AudioFormat.Encoding.ULAW, 1f, 8, 1000, 1000, 1f, false);

        LineUnavailableException exception = assertThrows(LineUnavailableException.class,
                () -> SoundPlayer.getSourceDataLine(unsupported));

        assertInstanceOf(IllegalArgumentException.class, exception.getCause());
    }
}
