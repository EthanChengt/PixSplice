package Pix.Splice;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class Resampler {

	private static final float RING_STRENGTH = 0.85f;

	private static final float RCAS_LIMIT = 0.25f - (1.0f / 16.0f);

	private Resampler() {
	}

	public enum Algorithm {
		LANCZOS,
		FSR
	}

	public enum Sharpen {
		OFF(0f),
		LIGHT(0.5f),
		MEDIUM(0.7071f),
		STRONG(0.8706f);

		final float scale;

		Sharpen(float scale) {
			this.scale = scale;
		}
	}

	public interface RowSource {
		void readRow(int row, int[] dst);
	}

	public interface RowSink {
		void writeRows(int firstRow, int[] data, int rowCount);
	}

	public interface Progress {
		void onProgress(int percent);
	}

	public static final class CancelledException extends RuntimeException {
		public CancelledException() {
			super("cancelled");
		}
	}

	public static final class Params {
		public Algorithm algorithm = Algorithm.LANCZOS;
		public Sharpen sharpen = Sharpen.LIGHT;
		public ExecutorService executor;
		public int threads = 1;
		public Progress progress;
		public AtomicBoolean cancel;
	}

	public static void resample(RowSource src, int sw, int sh, RowSink sink, int dw, int dh, Params params) {
		if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) {
			return;
		}
		final Params p = params != null ? params : new Params();
		final boolean grows = dw > sw || dh > sh;
		final boolean fsr = p.algorithm == Algorithm.FSR && dw >= sw && dh >= sh && grows;
		final boolean sharpen = grows && p.sharpen != Sharpen.OFF;

		if (sw == dw && sh == dh) {
			copyThrough(src, sw, sh, sink, p);
			return;
		}

		final Job job = new Job(src, sink, sw, sh, dw, dh, fsr, sharpen, p.sharpen.scale);
		final int bandCount = (dh + job.bandH - 1) / job.bandH;
		final AtomicInteger next = new AtomicInteger();
		final AtomicInteger done = new AtomicInteger();

		int threads = p.executor == null ? 1 : Math.max(1, Math.min(p.threads, bandCount));
		List<Future<?>> futures = new ArrayList<>(threads);
		for (int t = 1; t < threads; t++) {
			final Worker w = new Worker(job, p, next, done, bandCount);
			futures.add(p.executor.submit(w));
		}

		Throwable failure = null;
		try {
			new Worker(job, p, next, done, bandCount).run();
		} catch (Throwable e) {
			failure = e;
			job.aborted = true;
		}
		for (Future<?> f : futures) {
			try {
				f.get();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				job.aborted = true;
				if (failure == null) {
					failure = e;
				}
			} catch (ExecutionException e) {
				job.aborted = true;
				Throwable cause = e.getCause() != null ? e.getCause() : e;
				if (failure == null || (failure instanceof CancelledException && !(cause instanceof CancelledException))) {
					failure = cause;
				}
			}
		}
		if (failure instanceof OutOfMemoryError) {
			throw (OutOfMemoryError) failure;
		} else if (failure instanceof RuntimeException) {
			throw (RuntimeException) failure;
		} else if (failure != null) {
			throw new IllegalStateException(failure);
		}
	}

	private static void copyThrough(RowSource src, int w, int h, RowSink sink, Params p) {
		int[] row = new int[w];
		for (int y = 0; y < h; y++) {
			if (p.cancel != null && p.cancel.get()) {
				throw new CancelledException();
			}
			src.readRow(y, row);
			sink.writeRows(y, row, 1);
		}
		if (p.progress != null) {
			p.progress.onProgress(100);
		}
	}

	private static final class Job {
		final RowSource src;
		final RowSink sink;
		final int sw, sh, dw, dh;
		final boolean fsr;
		final boolean sharpen;
		final float sharpScale;
		volatile boolean aborted;
		int bandH;

		Weights wx, wy;

		int[] exM1, ex0, ex1, ex2;
		float[] exFrac;
		double invY;

		Job(RowSource src, RowSink sink, int sw, int sh, int dw, int dh,
				boolean fsr, boolean sharpen, float sharpScale) {
			this.src = src;
			this.sink = sink;
			this.sw = sw;
			this.sh = sh;
			this.dw = dw;
			this.dh = dh;
			this.fsr = fsr;
			this.sharpen = sharpen;
			this.sharpScale = sharpScale;

			if (fsr) {
				double invX = (double) sw / dw;
				invY = (double) sh / dh;
				exM1 = new int[dw];
				ex0 = new int[dw];
				ex1 = new int[dw];
				ex2 = new int[dw];
				exFrac = new float[dw];
				for (int x = 0; x < dw; x++) {
					double px = (x + 0.5) * invX - 0.5;
					int fx = (int) Math.floor(px);
					exFrac[x] = (float) (px - fx);
					exM1[x] = clamp(fx - 1, 0, sw - 1);
					ex0[x] = clamp(fx, 0, sw - 1);
					ex1[x] = clamp(fx + 1, 0, sw - 1);
					ex2[x] = clamp(fx + 2, 0, sw - 1);
				}
				bandH = 48;
			} else {
				wx = sw == dw ? null : computeWeights(sw, dw);
				wy = sh == dh ? null : computeWeights(sh, dh);
				double scaleY = (double) sh / dh;
				int supY = (int) Math.ceil(3.0 * Math.max(1.0, scaleY));
				long budgetInts = 2_000_000L;
				int maxTempRows = (int) Math.max(8L, budgetInts / Math.max(1, dw));
				int bh = (int) ((maxTempRows - 2 * supY - 2) / Math.max(1.0, scaleY));
				bandH = clamp(bh, 4, 128);
			}
		}

		Engine newEngine() {
			return fsr ? new EasuEngine(this) : new LanczosEngine(this);
		}
	}

	private abstract static class Engine {
		abstract void render(int r0, int r1, int[] out);
	}

	private static final class Worker implements Runnable {
		final Job job;
		final Params params;
		final AtomicInteger next;
		final AtomicInteger done;
		final int bandCount;

		Worker(Job job, Params params, AtomicInteger next, AtomicInteger done, int bandCount) {
			this.job = job;
			this.params = params;
			this.next = next;
			this.done = done;
			this.bandCount = bandCount;
		}

		@Override
		public void run() {
			final Engine engine = job.newEngine();
			final int dw = job.dw;
			final int dh = job.dh;
			final int halo = job.sharpen ? 1 : 0;
			int[] buf = new int[0];
			int[] out = new int[0];

			while (true) {
				if (job.aborted) {
					return;
				}
				if (params.cancel != null && params.cancel.get()) {
					job.aborted = true;
					throw new CancelledException();
				}
				int band = next.getAndIncrement();
				if (band >= bandCount) {
					return;
				}
				int y0 = band * job.bandH;
				int y1 = Math.min(dh, y0 + job.bandH);
				int r0 = Math.max(0, y0 - halo);
				int r1 = Math.min(dh, y1 + halo);

				int need = (r1 - r0) * dw;
				if (buf.length < need) {
					buf = new int[need];
				}
				engine.render(r0, r1, buf);

				int[] result = buf;
				if (job.sharpen) {
					int outNeed = (y1 - y0) * dw;
					if (out.length < outNeed) {
						out = new int[outNeed];
					}
					rcas(buf, r0, dw, dh, y0, y1, job.sharpScale, out);
					result = out;
				}
				job.sink.writeRows(y0, result, y1 - y0);

				int finished = done.incrementAndGet();
				if (params.progress != null) {
					params.progress.onProgress(Math.min(100, finished * 100 / bandCount));
				}
			}
		}
	}

	private static final class Weights {
		final int[] start;
		final int[] end;
		final float[][] w;
		final int[] near0;
		final int[] near1;
		final boolean ring;

		Weights(int size, boolean ring) {
			start = new int[size];
			end = new int[size];
			w = new float[size][];
			near0 = new int[size];
			near1 = new int[size];
			this.ring = ring;
		}
	}

	private static float lanczos3(double x) {
		x = Math.abs(x);
		if (x < 1e-8) {
			return 1f;
		}
		if (x >= 3.0) {
			return 0f;
		}
		double px = Math.PI * x;
		return (float) (3.0 * Math.sin(px) * Math.sin(px / 3.0) / (px * px));
	}

	private static Weights computeWeights(int srcSize, int dstSize) {
		double scale = (double) srcSize / dstSize;
		double filterScale = Math.max(1.0, scale);
		double support = 3.0 * filterScale;
		Weights result = new Weights(dstSize, scale <= 1.0);
		for (int i = 0; i < dstSize; i++) {
			double center = (i + 0.5) * scale;
			int lo = (int) Math.ceil(center - support - 0.5);
			int hi = (int) Math.floor(center + support - 0.5);
			if (lo < 0) {
				lo = 0;
			}
			if (hi > srcSize - 1) {
				hi = srcSize - 1;
			}
			if (hi < lo) {
				lo = clamp((int) center, 0, srcSize - 1);
				hi = lo;
			}
			float[] w = new float[hi - lo + 1];
			double sum = 0;
			for (int k = 0; k < w.length; k++) {
				float v = lanczos3((lo + k + 0.5 - center) / filterScale);
				w[k] = v;
				sum += v;
			}
			if (Math.abs(sum) < 1e-9) {
				java.util.Arrays.fill(w, 0f);
				w[clamp((int) center - lo, 0, w.length - 1)] = 1f;
			} else {
				for (int k = 0; k < w.length; k++) {
					w[k] = (float) (w[k] / sum);
				}
			}
			result.start[i] = lo;
			result.end[i] = hi + 1;
			result.w[i] = w;
			int f = (int) Math.floor(center - 0.5);
			result.near0[i] = clamp(f, 0, srcSize - 1);
			result.near1[i] = clamp(f + 1, 0, srcSize - 1);
		}
		return result;
	}

	private static float soften(float v, float lo, float hi) {
		if (v > hi) {
			return v - (v - hi) * RING_STRENGTH;
		}
		if (v < lo) {
			return v + (lo - v) * RING_STRENGTH;
		}
		return v;
	}

	private static int clamp255(float v) {
		int i = (int) (v + 0.5f);
		return i < 0 ? 0 : (i > 255 ? 255 : i);
	}

	private static int finish(float a, float r, float g, float b, int p0, int p1, boolean ring) {
		if (a <= 0.5f) {
			return 0;
		}
		float inv = 1f / a;
		float cr = r * inv;
		float cg = g * inv;
		float cb = b * inv;
		if (ring) {
			int a0 = p0 >>> 24;
			int a1 = p1 >>> 24;
			a = soften(a, Math.min(a0, a1), Math.max(a0, a1));
			if (a <= 0.5f) {
				return 0;
			}
			if (a0 > 0 || a1 > 0) {
				int r0 = (p0 >> 16) & 0xFF, g0 = (p0 >> 8) & 0xFF, b0 = p0 & 0xFF;
				int r1 = (p1 >> 16) & 0xFF, g1 = (p1 >> 8) & 0xFF, b1 = p1 & 0xFF;
				float rmin, rmax, gmin, gmax, bmin, bmax;
				if (a0 > 0 && a1 > 0) {
					rmin = Math.min(r0, r1);
					rmax = Math.max(r0, r1);
					gmin = Math.min(g0, g1);
					gmax = Math.max(g0, g1);
					bmin = Math.min(b0, b1);
					bmax = Math.max(b0, b1);
				} else if (a0 > 0) {
					rmin = rmax = r0;
					gmin = gmax = g0;
					bmin = bmax = b0;
				} else {
					rmin = rmax = r1;
					gmin = gmax = g1;
					bmin = bmax = b1;
				}
				cr = soften(cr, rmin, rmax);
				cg = soften(cg, gmin, gmax);
				cb = soften(cb, bmin, bmax);
			}
		}
		int ia = a >= 255f ? 255 : (int) (a + 0.5f);
		return (ia << 24) | (clamp255(cr) << 16) | (clamp255(cg) << 8) | clamp255(cb);
	}

	private static final class LanczosEngine extends Engine {
		private final Job j;
		private final int[] rowBuf;
		private final float[] fa, fr, fg, fb;
		private int[] temp = new int[0];

		LanczosEngine(Job j) {
			this.j = j;
			rowBuf = new int[j.sw];
			fa = new float[j.dw];
			fr = new float[j.dw];
			fg = new float[j.dw];
			fb = new float[j.dw];
		}

		@Override
		void render(int r0, int r1, int[] out) {
			final int dw = j.dw;
			final Weights wx = j.wx;
			final Weights wy = j.wy;

			int lo, hi;
			if (wy == null) {
				lo = r0;
				hi = r1;
			} else {
				lo = wy.start[r0];
				hi = wy.end[r1 - 1];
			}
			int rows = hi - lo;
			if (temp.length < rows * dw) {
				temp = new int[rows * dw];
			}
			for (int s = lo; s < hi; s++) {
				j.src.readRow(s, rowBuf);
				if (wx == null) {
					System.arraycopy(rowBuf, 0, temp, (s - lo) * dw, dw);
				} else {
					horizontal(wx, rowBuf, temp, (s - lo) * dw);
				}
			}
			if (wy == null) {
				System.arraycopy(temp, 0, out, 0, (r1 - r0) * dw);
				return;
			}
			for (int y = r0; y < r1; y++) {
				vertical(wy, y, lo, out, (y - r0) * dw);
			}
		}

		private void horizontal(Weights wx, int[] row, int[] out, int off) {
			final int dw = j.dw;
			final boolean ring = wx.ring;
			for (int x = 0; x < dw; x++) {
				int s = wx.start[x];
				float[] w = wx.w[x];
				float a = 0f, r = 0f, g = 0f, b = 0f;
				for (int k = 0; k < w.length; k++) {
					int p = row[s + k];
					float wa = w[k] * (p >>> 24);
					a += wa;
					r += wa * ((p >> 16) & 0xFF);
					g += wa * ((p >> 8) & 0xFF);
					b += wa * (p & 0xFF);
				}
				out[off + x] = finish(a, r, g, b,
						ring ? row[wx.near0[x]] : 0, ring ? row[wx.near1[x]] : 0, ring);
			}
		}

		private void vertical(Weights wy, int y, int lo, int[] out, int off) {
			final int dw = j.dw;
			java.util.Arrays.fill(fa, 0f);
			java.util.Arrays.fill(fr, 0f);
			java.util.Arrays.fill(fg, 0f);
			java.util.Arrays.fill(fb, 0f);
			int s = wy.start[y];
			float[] w = wy.w[y];
			for (int k = 0; k < w.length; k++) {
				int base = (s + k - lo) * dw;
				float wk = w[k];
				for (int x = 0; x < dw; x++) {
					int p = temp[base + x];
					float wa = wk * (p >>> 24);
					fa[x] += wa;
					fr[x] += wa * ((p >> 16) & 0xFF);
					fg[x] += wa * ((p >> 8) & 0xFF);
					fb[x] += wa * (p & 0xFF);
				}
			}
			if (wy.ring) {
				int n0 = (wy.near0[y] - lo) * dw;
				int n1 = (wy.near1[y] - lo) * dw;
				for (int x = 0; x < dw; x++) {
					out[off + x] = finish(fa[x], fr[x], fg[x], fb[x], temp[n0 + x], temp[n1 + x], true);
				}
			} else {
				for (int x = 0; x < dw; x++) {
					out[off + x] = finish(fa[x], fr[x], fg[x], fb[x], 0, 0, false);
				}
			}
		}
	}

	private static final float[] TAP_X = {0, 1, -1, 0, 1, 2, -1, 0, 1, 2, 0, 1};
	private static final float[] TAP_Y = {-1, -1, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2};

	private static final class EasuEngine extends Engine {
		private final Job j;
		private final int[] rowBuf;
		private final int[] idx = new int[12];
		private float[] lum = new float[0];
		private float[] cr = new float[0];
		private float[] cg = new float[0];
		private float[] cb = new float[0];
		private float[] ca = new float[0];

		private float dirX, dirY, len;

		EasuEngine(Job j) {
			this.j = j;
			rowBuf = new int[j.sw];
		}

		@Override
		void render(int r0, int r1, int[] out) {
			final int sw = j.sw;
			final int sh = j.sh;
			final int dw = j.dw;
			final double invY = j.invY;

			int fyFirst = (int) Math.floor((r0 + 0.5) * invY - 0.5);
			int fyLast = (int) Math.floor((r1 - 1 + 0.5) * invY - 0.5);
			int rowBase = clamp(fyFirst - 1, 0, sh - 1);
			int rowEnd = clamp(fyLast + 2, 0, sh - 1);
			int rowCount = rowEnd - rowBase + 1;

			int need = rowCount * sw;
			if (lum.length < need) {
				lum = new float[need];
				cr = new float[need];
				cg = new float[need];
				cb = new float[need];
				ca = new float[need];
			}
			for (int rr = 0; rr < rowCount; rr++) {
				j.src.readRow(rowBase + rr, rowBuf);
				int o = rr * sw;
				for (int x = 0; x < sw; x++) {
					int p = rowBuf[x];
					float a = p >>> 24;
					float k = a * (1f / 255f);
					float r = ((p >> 16) & 0xFF) * k;
					float g = ((p >> 8) & 0xFF) * k;
					float b = (p & 0xFF) * k;
					ca[o + x] = a;
					cr[o + x] = r;
					cg[o + x] = g;
					cb[o + x] = b;
					lum[o + x] = (0.5f * b + 0.5f * r + g) * (1f / 255f);
				}
			}

			for (int y = r0; y < r1; y++) {
				double py = (y + 0.5) * invY - 0.5;
				int fy = (int) Math.floor(py);
				float ppy = (float) (py - fy);
				int rM1 = (clamp(fy - 1, 0, sh - 1) - rowBase) * sw;
				int rA = (clamp(fy, 0, sh - 1) - rowBase) * sw;
				int rB = (clamp(fy + 1, 0, sh - 1) - rowBase) * sw;
				int rC = (clamp(fy + 2, 0, sh - 1) - rowBase) * sw;
				int o = (y - r0) * dw;
				for (int x = 0; x < dw; x++) {
					out[o + x] = easu(x, rM1, rA, rB, rC, ppy);
				}
			}
		}

		private void setF(float w, float lA, float lB, float lC, float lD, float lE) {
			float dc = lD - lC;
			float cbv = lC - lB;
			float lenX = Math.max(Math.abs(dc), Math.abs(cbv));
			float dX = lD - lB;
			dirX += dX * w;
			float lx = 0f;
			if (lenX > 0f) {
				lx = Math.abs(dX) / lenX;
				if (lx > 1f) {
					lx = 1f;
				}
			}
			len += lx * lx * w;

			float ec = lE - lC;
			float ca2 = lC - lA;
			float lenY = Math.max(Math.abs(ec), Math.abs(ca2));
			float dY = lE - lA;
			dirY += dY * w;
			float ly = 0f;
			if (lenY > 0f) {
				ly = Math.abs(dY) / lenY;
				if (ly > 1f) {
					ly = 1f;
				}
			}
			len += ly * ly * w;
		}

		private int easu(int x, int rM1, int rA, int rB, int rC, float ppy) {
			final int[] id = idx;
			final int xm = j.exM1[x];
			final int x0 = j.ex0[x];
			final int x1 = j.ex1[x];
			final int x2 = j.ex2[x];
			final float ppx = j.exFrac[x];

			id[0] = rM1 + x0;
			id[1] = rM1 + x1;
			id[2] = rA + xm;
			id[3] = rA + x0;
			id[4] = rA + x1;
			id[5] = rA + x2;
			id[6] = rB + xm;
			id[7] = rB + x0;
			id[8] = rB + x1;
			id[9] = rB + x2;
			id[10] = rC + x0;
			id[11] = rC + x1;

			final float[] L = lum;
			float bL = L[id[0]], cL = L[id[1]], eL = L[id[2]], fL = L[id[3]];
			float gL = L[id[4]], hL = L[id[5]], iL = L[id[6]], jL = L[id[7]];
			float kL = L[id[8]], lL = L[id[9]], nL = L[id[10]], oL = L[id[11]];

			dirX = 0f;
			dirY = 0f;
			len = 0f;
			float ipx = 1f - ppx;
			float ipy = 1f - ppy;
			setF(ipx * ipy, bL, eL, fL, gL, jL);
			setF(ppx * ipy, cL, fL, gL, hL, kL);
			setF(ipx * ppy, fL, iL, jL, kL, nL);
			setF(ppx * ppy, gL, jL, kL, lL, oL);

			float dirR = dirX * dirX + dirY * dirY;
			boolean zro = dirR < (1.0f / 32768.0f);
			float rs = zro ? 1f : (float) (1.0 / Math.sqrt(dirR));
			float dx = (zro ? 1f : dirX) * rs;
			float dy = dirY * rs;

			float ln = len * 0.5f;
			ln *= ln;
			float stretch = (dx * dx + dy * dy) / Math.max(Math.abs(dx), Math.abs(dy));
			float l2x = 1f + (stretch - 1f) * ln;
			float l2y = 1f - 0.5f * ln;
			float lob = 0.5f + ((0.25f - 0.04f) - 0.5f) * ln;
			float clp = 1f / lob;

			float aW = 0f, aR = 0f, aG = 0f, aB = 0f, aA = 0f;
			for (int t = 0; t < 12; t++) {
				float offX = TAP_X[t] - ppx;
				float offY = TAP_Y[t] - ppy;
				float vx = (offX * dx + offY * dy) * l2x;
				float vy = (offX * (-dy) + offY * dx) * l2y;
				float d2 = vx * vx + vy * vy;
				if (d2 > clp) {
					d2 = clp;
				}
				float wB = 0.4f * d2 - 1f;
				float wA = lob * d2 - 1f;
				wB *= wB;
				wA *= wA;
				wB = 1.5625f * wB - 0.5625f;
				float w = wB * wA;
				int q = id[t];
				aW += w;
				aR += w * cr[q];
				aG += w * cg[q];
				aB += w * cb[q];
				aA += w * ca[q];
			}

			int q3 = id[3], q4 = id[4], q7 = id[7], q8 = id[8];
			float r, g, b, a;
			if (Math.abs(aW) < 1e-6f) {
				r = cr[q3];
				g = cg[q3];
				b = cb[q3];
				a = ca[q3];
			} else {
				float inv = 1f / aW;
				r = aR * inv;
				g = aG * inv;
				b = aB * inv;
				a = aA * inv;
				r = Math.max(Math.min(r, max4(cr, q3, q4, q7, q8)), min4(cr, q3, q4, q7, q8));
				g = Math.max(Math.min(g, max4(cg, q3, q4, q7, q8)), min4(cg, q3, q4, q7, q8));
				b = Math.max(Math.min(b, max4(cb, q3, q4, q7, q8)), min4(cb, q3, q4, q7, q8));
				a = Math.max(Math.min(a, max4(ca, q3, q4, q7, q8)), min4(ca, q3, q4, q7, q8));
			}
			if (a < 0.5f) {
				return 0;
			}
			float sc = 255f / a;
			int ia = a >= 255f ? 255 : (int) (a + 0.5f);
			return (ia << 24) | (clamp255(r * sc) << 16) | (clamp255(g * sc) << 8) | clamp255(b * sc);
		}

		private static float min4(float[] v, int a, int b, int c, int d) {
			return Math.min(Math.min(v[a], v[b]), Math.min(v[c], v[d]));
		}

		private static float max4(float[] v, int a, int b, int c, int d) {
			return Math.max(Math.max(v[a], v[b]), Math.max(v[c], v[d]));
		}
	}

	private static float rcasLobe(float b, float d, float f, float h, float e) {
		float mn4 = Math.min(Math.min(b, d), Math.min(f, h));
		float mx4 = Math.max(Math.max(b, d), Math.max(f, h));
		float hitMin = Math.min(mn4, e) / (4f * Math.max(mx4, 1e-4f));
		float den = 4f * mn4 - 4f;
		if (den > -1e-4f) {
			den = -1e-4f;
		}
		float hitMax = (1f - Math.max(mx4, e)) / den;
		return Math.max(-hitMin, hitMax);
	}

	private static void rcas(int[] in, int r0, int dw, int dh, int y0, int y1, float scale, int[] out) {
		final float k = 1f / 255f;
		for (int y = y0; y < y1; y++) {
			int ru = Math.max(0, y - 1);
			int rd = Math.min(dh - 1, y + 1);
			int rowC = (y - r0) * dw;
			int rowU = (ru - r0) * dw;
			int rowD = (rd - r0) * dw;
			int o = (y - y0) * dw;
			for (int x = 0; x < dw; x++) {
				int e = in[rowC + x];
				int ea = e >>> 24;
				if (ea == 0) {
					out[o + x] = e;
					continue;
				}
				int xl = x > 0 ? x - 1 : 0;
				int xr = x < dw - 1 ? x + 1 : x;
				int b = in[rowU + x];
				int d = in[rowC + xl];
				int f = in[rowC + xr];
				int h = in[rowD + x];
				if ((b >>> 24) == 0) b = e;
				if ((d >>> 24) == 0) d = e;
				if ((f >>> 24) == 0) f = e;
				if ((h >>> 24) == 0) h = e;

				float eR = ((e >> 16) & 0xFF) * k, eG = ((e >> 8) & 0xFF) * k, eB = (e & 0xFF) * k;
				float bR = ((b >> 16) & 0xFF) * k, bG = ((b >> 8) & 0xFF) * k, bB = (b & 0xFF) * k;
				float dR = ((d >> 16) & 0xFF) * k, dG = ((d >> 8) & 0xFF) * k, dB = (d & 0xFF) * k;
				float fR = ((f >> 16) & 0xFF) * k, fG = ((f >> 8) & 0xFF) * k, fB = (f & 0xFF) * k;
				float hR = ((h >> 16) & 0xFF) * k, hG = ((h >> 8) & 0xFF) * k, hB = (h & 0xFF) * k;

				float lobeR = rcasLobe(bR, dR, fR, hR, eR);
				float lobeG = rcasLobe(bG, dG, fG, hG, eG);
				float lobeB = rcasLobe(bB, dB, fB, hB, eB);
				float lobe = Math.max(-RCAS_LIMIT, Math.min(Math.max(lobeR, Math.max(lobeG, lobeB)), 0f)) * scale;

				float bL = 0.5f * bB + 0.5f * bR + bG;
				float dL = 0.5f * dB + 0.5f * dR + dG;
				float fL = 0.5f * fB + 0.5f * fR + fG;
				float hL = 0.5f * hB + 0.5f * hR + hG;
				float eL = 0.5f * eB + 0.5f * eR + eG;
				float mx = Math.max(Math.max(bL, dL), Math.max(Math.max(eL, fL), hL));
				float mn = Math.min(Math.min(bL, dL), Math.min(Math.min(eL, fL), hL));
				float nz = 0.25f * (bL + dL + fL + hL) - eL;
				nz = Math.abs(nz) / Math.max(mx - mn, 1e-4f);
				if (nz > 1f) {
					nz = 1f;
				}
				lobe *= 1f - 0.5f * nz;

				if (lobe > -1e-5f) {
					out[o + x] = e;
					continue;
				}
				float rcp = 1f / (4f * lobe + 1f);
				float r = (lobe * (bR + dR + hR + fR) + eR) * rcp;
				float g = (lobe * (bG + dG + hG + fG) + eG) * rcp;
				float bl = (lobe * (bB + dB + hB + fB) + eB) * rcp;
				out[o + x] = (ea << 24) | (clamp255(r * 255f) << 16) | (clamp255(g * 255f) << 8) | clamp255(bl * 255f);
			}
		}
	}

	private static int clamp(int v, int lo, int hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}
}
