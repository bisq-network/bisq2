package bisq.common.validation.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class MazaAddressValidationTest {
    private final MazaAddressValidation validation = MazaAddressValidation.getInstance();

    @Test
    public void testValidAddresses() {
        assertTrue(validation.isValid("MPyj2TSiJ3mUjwFQ6Yzm278x7w4kmDWwhC")); // P2PKH, version byte 50
        assertTrue(validation.isValid("MD7N5bMQxxZ37KLJ2Xte1nKZBZeoiae3LS")); // P2PKH from a mainnet block
        // Synthetic fixtures; no explorer transaction or wallet assumed. Mainnet parameters:
        // https://github.com/SamiAhmed7777/maza/blob/03e8f72746757b603d9855d3130cbffcd5100430/src/chainparams.cpp
        // P2SH: Base58Check(0x09 || 000102030405060708090a0b0c0d0e0f10111213).
        // Append the first four bytes of double SHA-256 (3f183c3c) before Base58 encoding.
        assertTrue(validation.isValid("4d3T51GDiyDMgsKLHTiHxZ6VmE41H6tz7M"));
        // BIP173: HRP maza, witness version 0, 20-byte program 1415161718191a1b1c1d1e1f2021222324252627.
        // Convert the program from 8 to 5 bits and append Bech32 checksum 8699he.
        assertTrue(validation.isValid("maza1qzs23v9ccrydpk8qarc0jqgfzyvjz2f388699he"));
        assertTrue(validation.isValid("MAZA1QZS23V9CCRYDPK8QARC0JQGFZYVJZ2F388699HE")); // Same fixture, upper case
        assertTrue(validation.isValid("MAZA1ZZZZZZZZZZZZZZZZZZZZZZZdsugbn")); // Base58Check that shares the "maza1" prefix
    }

    @Test
    public void testInvalidAddresses() {
        assertFalse(validation.isValid("1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa")); // Bitcoin P2PKH, version byte 0
        assertFalse(validation.isValid("3J98t1WpEZ73CNmQviecrnyiWrnqRhWNLy")); // Bitcoin P2SH, version byte 5
        assertFalse(validation.isValid("Lg3PX8wRWmApFCoCMAsPF5P9dPHYQHEWKW")); // Litecoin P2PKH, version byte 48
        assertFalse(validation.isValid("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4")); // wrong human readable part

        assertFalse(validation.isValid("MPyj2TSiJ3mUjwFQ6Yzm278x7w4kmDWwhD")); // broken base58 checksum
        assertFalse(validation.isValid("maza1qzs23v9ccrydpk8qarc0jqgfzyvjz2f388699hq")); // broken bech32 checksum
        assertFalse(validation.isValid("maza1QZS23V9CCRYDPK8QARC0JQGFZYVJZ2F388699HE")); // mixed case bech32
        assertFalse(validation.isValid("MAZA1QMUL\u212ARXQY4YHAKSZHRYKUG0WHFR480ZKUD7VSD2")); // non-ASCII look-alike character

        assertFalse(validation.isValid("M")); // too short
        assertFalse(validation.isValid("")); // Empty string
        assertFalse(validation.isValid(null));
    }
}
