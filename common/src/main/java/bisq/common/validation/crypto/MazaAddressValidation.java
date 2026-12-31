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

package bisq.common.validation.crypto;

import bisq.common.validation.Validation;
import lombok.Getter;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Validates MazaCoin (MAZA) addresses.
 * <p>
 * MazaCoin is a Bitcoin fork, so it uses the same address encodings with its own version bytes:
 * <ul>
 *     <li>Base58Check P2PKH, version byte 50 (addresses start with {@code M})</li>
 *     <li>Base58Check P2SH, version byte 9 (addresses start with {@code 4})</li>
 *     <li>Bech32 native segwit, human readable part {@code maza}</li>
 * </ul>
 * Unlike {@link GenericAddressValidation} this verifies the checksum and the version byte, so a
 * mistyped address is rejected instead of being accepted as a plausible looking string.
 * <p>
 * MazaCoin activates BIP141 (witness version 0) but has no taproot deployment, so only witness
 * version 0 programs of 20 (P2WPKH) or 32 (P2WSH) bytes are accepted.
 */
public class MazaAddressValidation implements Validation {
    @Getter
    public final String i18nKey = "validation.address.invalid";

    private static final String BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final int P2PKH_VERSION = 50;
    private static final int P2SH_VERSION = 9;
    private static final int BASE58_CHECK_LENGTH = 1 + 20 + 4;

    private static final String BECH32_HRP = "maza";
    private static final String BECH32_CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l";
    private static final int BECH32_CONST = 1;
    private static final int[] BECH32_GENERATOR = {0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3};

    private static MazaAddressValidation instance;

    public static MazaAddressValidation getInstance() {
        if (instance == null) {
            instance = new MazaAddressValidation();
        }
        return instance;
    }

    @Override
    public boolean isValid(String address) {
        if (address == null || address.isEmpty()) {
            return false;
        }
        for (int i = 0; i < address.length(); i++) {
            if (address.charAt(i) > 0x7f) {
                return false; // addresses are ASCII; reject look-alike characters before any case folding
            }
        }
        if (address.toLowerCase(Locale.ROOT).startsWith(BECH32_HRP + "1")) {
            // A Base58Check address can share the "maza1" prefix (e.g. "MAZA1ZZZ..."), so fall back to it
            return isValidBech32(address) || isValidBase58Check(address);
        }
        return isValidBase58Check(address);
    }

    private static boolean isValidBase58Check(String address) {
        byte[] decoded = base58Decode(address);
        if (decoded == null || decoded.length != BASE58_CHECK_LENGTH) {
            return false;
        }
        int version = decoded[0] & 0xff;
        if (version != P2PKH_VERSION && version != P2SH_VERSION) {
            return false;
        }
        byte[] payload = Arrays.copyOfRange(decoded, 0, decoded.length - 4);
        byte[] checksum = Arrays.copyOfRange(decoded, decoded.length - 4, decoded.length);
        return Arrays.equals(checksum, doubleSha256(payload, 4));
    }

    private static byte[] base58Decode(String input) {
        BigInteger value = BigInteger.ZERO;
        int leadingOnes = 0;
        for (int i = 0; i < input.length(); i++) {
            int digit = BASE58_ALPHABET.indexOf(input.charAt(i));
            if (digit < 0) {
                return null;
            }
            if (i == leadingOnes && digit == 0) {
                leadingOnes++;
            }
            value = value.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(digit));
        }
        byte[] raw = value.toByteArray();
        // BigInteger adds a sign byte for values with the high bit set
        int offset = (raw.length > 1 && raw[0] == 0) ? 1 : 0;
        byte[] out = new byte[leadingOnes + raw.length - offset];
        System.arraycopy(raw, offset, out, leadingOnes, raw.length - offset);
        return out;
    }

    private static byte[] doubleSha256(byte[] data, int length) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] first = sha256.digest(data);
            sha256.reset();
            byte[] second = sha256.digest(first);
            return Arrays.copyOf(second, length);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static boolean isValidBech32(String address) {
        String lower = address.toLowerCase(Locale.ROOT);
        String upper = address.toUpperCase(Locale.ROOT);
        if (!address.equals(lower) && !address.equals(upper)) {
            return false; // mixed case is invalid
        }
        int separator = lower.lastIndexOf('1');
        if (separator < 1 || separator + 8 > lower.length()) {
            return false; // need a human readable part, the separator, a witness version and a checksum
        }
        String hrp = lower.substring(0, separator);
        if (!hrp.equals(BECH32_HRP)) {
            return false;
        }
        String dataPart = lower.substring(separator + 1);
        int[] data = new int[dataPart.length()];
        for (int i = 0; i < dataPart.length(); i++) {
            int value = BECH32_CHARSET.indexOf(dataPart.charAt(i));
            if (value < 0) {
                return false;
            }
            data[i] = value;
        }
        if (polymod(hrp, data) != BECH32_CONST) {
            return false;
        }
        int witnessVersion = data[0];
        if (witnessVersion != 0) {
            return false; // no taproot deployment on MazaCoin
        }
        int[] programData = Arrays.copyOfRange(data, 1, data.length - 6);
        byte[] program = convertBits(programData, 5, 8);
        if (program == null) {
            return false;
        }
        return program.length == 20 || program.length == 32;
    }

    private static int polymod(String hrp, int[] data) {
        int checksum = 1;
        for (int value : hrpExpand(hrp)) {
            checksum = polymodStep(checksum, value);
        }
        for (int value : data) {
            checksum = polymodStep(checksum, value);
        }
        return checksum;
    }

    private static int polymodStep(int checksum, int value) {
        int top = checksum >>> 25;
        checksum = ((checksum & 0x1ffffff) << 5) ^ value;
        for (int i = 0; i < 5; i++) {
            if (((top >>> i) & 1) != 0) {
                checksum ^= BECH32_GENERATOR[i];
            }
        }
        return checksum;
    }

    private static int[] hrpExpand(String hrp) {
        int[] expanded = new int[hrp.length() * 2 + 1];
        for (int i = 0; i < hrp.length(); i++) {
            expanded[i] = hrp.charAt(i) >>> 5;
        }
        expanded[hrp.length()] = 0;
        for (int i = 0; i < hrp.length(); i++) {
            expanded[hrp.length() + 1 + i] = hrp.charAt(i) & 31;
        }
        return expanded;
    }

    private static byte[] convertBits(int[] data, int fromBits, int toBits) {
        int accumulator = 0;
        int bits = 0;
        int maxValue = (1 << toBits) - 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int value : data) {
            if (value < 0 || (value >>> fromBits) != 0) {
                return null;
            }
            accumulator = (accumulator << fromBits) | value;
            bits += fromBits;
            while (bits >= toBits) {
                bits -= toBits;
                out.write((accumulator >>> bits) & maxValue);
            }
        }
        if (bits >= fromBits || ((accumulator << (toBits - bits)) & maxValue) != 0) {
            return null; // non zero or oversized padding
        }
        return out.toByteArray();
    }
}
