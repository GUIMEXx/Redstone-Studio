package fr.guimex.redstoneengineering.binary;

public final class UnsignedBitReader {
    private UnsignedBitReader() {
    }

    /**
     * Convertit une séquence binaire non signée en entier.
     * La lecture s'effectue du bit de poids fort vers le bit
     * de poids faible.
     *
     * @param bits séquence de 1 à 32 caractères binaires
     * @return la valeur comprise entre 0 et 4 294 967 295
     * @throws IllegalArgumentException si la séquence est nulle,
     *                                  vide, trop longue ou contient un caractère
     *                                  invalide
     */

    public static long readUnsigned(String bits) {

        if (bits == null) {
            throw new IllegalArgumentException("Bits must not be null");
        } else if (bits.isEmpty()) {
            throw new IllegalArgumentException("Bits must not be empty");
        } else if (bits.length() > 32) {
            throw new IllegalArgumentException("Bits must not exceed 32 characters");
        }

        long result = 0;

        for (int i = 0; i < bits.length(); i++) {

            char bit = bits.charAt(i);

            if (bit == '0') {
                result = result * 2;
            } else if (bit == '1') {
                result = result * 2 + 1;
            } else {
                throw new IllegalArgumentException("Bits must contain only 0 or 1");
            }
        }

        return result;
    }

}