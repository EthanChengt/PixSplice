package Pix.Splice;

import android.graphics.Bitmap;

public final class ImageScaler {

	private ImageScaler() {
	}

	public static Resampler.Params defaultParams() {
		Resampler.Params p = new Resampler.Params();
		p.algorithm = Resampler.Algorithm.LANCZOS;
		p.sharpen = Resampler.Sharpen.LIGHT;
		return p;
	}

	public static void scaleInto(final Bitmap src, final int sx, final int sy, final int sw, final int sh,
			final Bitmap dst, final int dx, final int dy, final int dw, final int dh) {
		scaleInto(src, sx, sy, sw, sh, dst, dx, dy, dw, dh, defaultParams());
	}

	public static void scaleInto(final Bitmap src, final int sx, final int sy, final int sw, final int sh,
			final Bitmap dst, final int dx, final int dy, final int dw, final int dh, Resampler.Params params) {
		if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) {
			return;
		}
		Resampler.Params p = params != null ? params : defaultParams();
		if (p.executor == null) {
			p.executor = AppExecutors.compute();
			p.threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
		}
		Resampler.RowSource source = (row, out) -> src.getPixels(out, 0, sw, sx, sy + row, sw, 1);
		Resampler.RowSink sink = (first, data, count) -> {
			synchronized (dst) {
				dst.setPixels(data, 0, dw, dx, dy + first, dw, count);
			}
		};
		Resampler.resample(source, sw, sh, sink, dw, dh, p);
	}
}
