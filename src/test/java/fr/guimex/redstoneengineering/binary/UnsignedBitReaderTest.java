package fr.guimex.redstoneengineering.binary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class UnsignedBitReaderTest {

    @Test
    void shouldConvertBinaryToDecimal() {
        assertEquals(5L, UnsignedBitReader.readUnsigned("0101"));
    }

    @Test
    void shouldConvertZero() {
        assertEquals(0L, UnsignedBitReader.readUnsigned("0000"));
    }

    @Test
    void shouldConvertSingleZero() {
        assertEquals(0L, UnsignedBitReader.readUnsigned("0"));
    }

    @Test
    void shouldConvertSingleOne() {
        assertEquals(1L, UnsignedBitReader.readUnsigned("1"));
    }

    @Test
    void shouldConvertEightBits() {
        assertEquals(214L, UnsignedBitReader.readUnsigned("11010110"));
    }

    @Test
    void shouldConvertMaximumValue() {
        assertEquals(4_294_967_295L, UnsignedBitReader.readUnsigned("1".repeat(32)));
    }

    @Test
    void shouldRejectNullInput() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UnsignedBitReader.readUnsigned(null));
    }

    @Test
    void shouldRejectEmptyInput() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UnsignedBitReader.readUnsigned(""));
    }

    @Test
    void shouldRejectTooManyBits() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UnsignedBitReader.readUnsigned("1".repeat(33)));
    }

    @Test
    void shouldRejectInvalidCharacter() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UnsignedBitReader.readUnsigned("10102"));
    }

    @Test
    void shouldRejectWhitespace() {
        assertThrows(
                IllegalArgumentException.class,
                () -> UnsignedBitReader.readUnsigned(" 1010"));
    }
}