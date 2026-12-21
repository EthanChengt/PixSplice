package Pix.Splice;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.LruCache;
import android.widget.ImageView;

public final class ThumbnailLoader {

	private final Context appContext;
	private final int targetEdge;
	private final LruCache<Uri, Bitmap> cache;

	public ThumbnailLoader(Context context, int targetEdgePx) {
		this.appContext = context.getApplicationContext();
		this.targetEdge = Math.max(64, targetEdgePx);
		int cacheBytes = (int) Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / 8L);
		this.cache = new LruCache<Uri, Bitmap>(cacheBytes) {
			@Override
			protected int sizeOf(Uri key, Bitmap value) {
				return value.getByteCount();
			}
		};
	}

	public void load(final ImageView view, final Uri uri) {
		view.setTag(uri);
		Bitmap cached = cache.get(uri);
		if (cached != null) {
			view.setImageBitmap(cached);
			return;
		}
		view.setImageDrawable(null);
		AppExecutors.thumbnails().execute(() -> {
			Bitmap bitmap = ImageDecodeUtil.decodeThumbnail(appContext, uri, targetEdge);
			if (bitmap == null) {
				return;
			}
			cache.put(uri, bitmap);
			AppExecutors.runOnMain(() -> {
				if (uri.equals(view.getTag())) {
					view.setImageBitmap(bitmap);
				}
			});
		});
	}

	public void clear() {
		cache.evictAll();
	}
}
