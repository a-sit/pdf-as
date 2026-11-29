package at.gv.egiz.pdfas.common.utils;

import lombok.NonNull;

/** The two byte ranges covered by a PDF signature, excluding its contents gap. */
public record ByteRange(int firstOffset, int firstLength, int secondOffset, int secondLength) {
    /** Returns the PDF byte-range representation as a new array. */
    public int @NonNull[] toPdfByteRangeArray() {
        return new int[] { firstOffset, firstLength, secondOffset, secondLength };
    }

    /** Returns the excluded gap's inclusive start and end indices as a new array. */
    public int @NonNull[] toExcludedRange() {
        return new int[] {
            firstOffset + firstLength, // exclude start
            secondOffset - 1 // exclude end
        };
    }
}
