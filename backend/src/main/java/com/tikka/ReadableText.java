package com.tikka;

/** Rules for texts that people write and others read. */
public final class ReadableText {

	private static final String SOMETHING_VISIBLE = "(?s)(?=.*[\\p{L}\\p{N}\\p{P}\\p{S}&&[^\\u2800\\u3164\\u115F\\u1160\\uFFA0]])";

	/** One line with something to see in it, and no marks that turn the text around it. */
	public static final String LINE = SOMETHING_VISIBLE + "[^\\p{Cc}\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]*";

	/** The same with line breaks. PostgreSQL takes no NUL. */
	public static final String LINES = SOMETHING_VISIBLE + "[^\\x00\\u202A-\\u202E\\u2066-\\u2069]*";

	private ReadableText() {
	}

}
