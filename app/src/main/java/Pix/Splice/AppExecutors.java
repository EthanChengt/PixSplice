package Pix.Splice;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class AppExecutors {

	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private static final ExecutorService WORKER = pool(1, "pinjian-worker");

	private static final ExecutorService THUMBNAILS = pool(2, "pinjian-thumb");

	private static final ExecutorService COMPUTE =
			pool(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()) - 1), "pinjian-compute");

	private AppExecutors() {
	}

	private static ExecutorService pool(int threads, String prefix) {
		ThreadPoolExecutor executor = new ThreadPoolExecutor(threads, threads, 10L, TimeUnit.SECONDS,
				new LinkedBlockingQueue<>(), factory(prefix));
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	private static ThreadFactory factory(final String prefix) {
		final AtomicInteger counter = new AtomicInteger();
		return runnable -> {
			Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
			thread.setDaemon(true);
			return thread;
		};
	}

	public static ExecutorService worker() {
		return WORKER;
	}

	public static ExecutorService thumbnails() {
		return THUMBNAILS;
	}

	public static ExecutorService compute() {
		return COMPUTE;
	}

	public static void runOnMain(Runnable runnable) {
		if (Looper.myLooper() == Looper.getMainLooper()) {
			runnable.run();
		} else {
			MAIN.post(runnable);
		}
	}
}
