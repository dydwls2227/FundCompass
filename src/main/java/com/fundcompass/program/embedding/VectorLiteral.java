package com.fundcompass.program.embedding;

/** pgvector 텍스트 표현 {@code [0.1,0.2,...]} */
public final class VectorLiteral {

    public static String of(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }

    private VectorLiteral() {
    }
}
