package bisq.common.validation.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class MazaAddressValidationTest {
    private final MazaAddressValidation validation = MazaAddressValidation.getInstance();

    @Test
    public void testValidAddresses() {
        assertTrue(validation.isValid("MPyj2TSiJ3mUjwFQ6Yzm278x7w4kmDWwhC")); // P2PKH, version byte 50
        assertTrue(validation.isValid("MD7N5bMQxxZ37KLJ2Xte1nKZBZeoiae3LS")); // P2PKH from a mainnet block
        assertTrue(validation.isValid("4gWasxcKk3avCgnkNDZDy4MvnPpogpNRgM")); // P2SH, version byte 9
        assertTrue(validation.isValid("maza1qghm3csx2f2hc8upw74gsu2z808lw70g636uhw7")); // Bech32 P2WPKH
        assertTrue(validation.isValid("MAZA1QGHM3CSX2F2HC8UPW74GSU2Z808LW70G636UHW7")); // Bech32, upper case
        assertTrue(validation.isValid("MAZA1ZZZZZZZZZZZZZZZZZZZZZZZdsugbn")); // Base58Check that shares the "maza1" prefix
    }

    @Test
    public void testInvalidAddresses() {
        assertFalse(validation.isValid("1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa")); // Bitcoin P2PKH, version byte 0
        assertFalse(validation.isValid("3J98t1WpEZ73CNmQviecrnyiWrnqRhWNLy")); // Bitcoin P2SH, version byte 5
        assertFalse(validation.isValid("Lg3PX8wRWmApFCoCMAsPF5P9dPHYQHEWKW")); // Litecoin P2PKH, version byte 48
        assertFalse(validation.isValid("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4")); // wrong human readable part

        assertFalse(validation.isValid("MPyj2TSiJ3mUjwFQ6Yzm278x7w4kmDWwhD")); // broken base58 checksum
        assertFalse(validation.isValid("maza1qghm3csx2f2hc8upw74gsu2z808lw70g636uhw8")); // broken bech32 checksum
        assertFalse(validation.isValid("maza1Qghm3csx2f2hc8upw74gsu2z808lw70g636uhw7")); // mixed case bech32
        assertFalse(validation.isValid("MAZA1QMUL\u212ARXQY4YHAKSZHRYKUG0WHFR480ZKUD7VSD2")); // non-ASCII look-alike character

        assertFalse(validation.isValid("M")); // too short
        assertFalse(validation.isValid("")); // Empty string
        assertFalse(validation.isValid(null));
    }
}
