package Pix.Splice;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class FileNaming {

	private static final String PATTERN = "yyyyMMddHHmmssSSS";

	private static long lastMillis = 0L;

	private FileNaming() {
	}

	private static String format(long millis) {
		return new SimpleDateFormat(PATTERN, Locale.CHINA).format(new Date(millis));
	}

	public static synchronized String nextUniqueTimestamp() {
		long now = System.currentTimeMillis();
		if (now <= lastMillis) {
			now = lastMillis + 1;
		}
		lastMillis = now;
		return format(now);
	}

	public static String fileName(String extension) {
		return nextUniqueTimestamp() + "." + extension;
	}

	public static String batchFileName(String batchTimestamp, int index, String extension) {
		return String.format(Locale.US, "%s_%03d.%s", batchTimestamp, index + 1, extension);
	}
}
