package Pix.Splice;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class BatchImageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

	private static final int VIEW_TYPE_IMAGE = 0;
	private static final int VIEW_TYPE_ADD = 1;

	public interface OnItemClickListener {
		void onClick(BatchItem item, int position);
	}

	public interface OnAddClickListener {
		void onAddClick();
	}

	public interface OnDeleteClickListener {
		void onDeleteClick(BatchItem item, int position);
	}

	private final List<BatchItem> items;
	private final OnItemClickListener clickListener;
	private OnAddClickListener addClickListener;
	private OnDeleteClickListener deleteClickListener;

	private int deletableItemPosition = -1;

	private ThumbnailLoader thumbnailLoader;

	public BatchImageAdapter(List<BatchItem> items, OnItemClickListener clickListener) {
		this.items = items;
		this.clickListener = clickListener;
	}

	public void setThumbnailLoader(ThumbnailLoader loader) {
		this.thumbnailLoader = loader;
	}

	public void setOnAddClickListener(OnAddClickListener listener) {
		this.addClickListener = listener;
	}

	public void setOnDeleteClickListener(OnDeleteClickListener listener) {
		this.deleteClickListener = listener;
	}

	public void clearDeletableState() {
		if (deletableItemPosition != -1) {
			int old = deletableItemPosition;
			deletableItemPosition = -1;
			if (old < items.size()) {
				notifyItemChanged(old);
			}
		}
	}

	@Override
	public int getItemViewType(int position) {
		return position < items.size() ? VIEW_TYPE_IMAGE : VIEW_TYPE_ADD;
	}

	@NonNull
	@Override
	public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		if (viewType == VIEW_TYPE_ADD) {
			View view = LayoutInflater.from(parent.getContext())
					.inflate(R.layout.item_batch_add, parent, false);
			return new AddViewHolder(view);
		}
		View view = LayoutInflater.from(parent.getContext())
				.inflate(R.layout.item_batch_image, parent, false);
		return new ImageViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull RecyclerView.ViewHolder rawHolder, int position) {
		if (rawHolder instanceof AddViewHolder) {
			AddViewHolder holder = (AddViewHolder) rawHolder;
			holder.itemView.setOnClickListener(v -> {
				if (addClickListener != null) {
					addClickListener.onAddClick();
				}
			});
			return;
		}

		ImageViewHolder holder = (ImageViewHolder) rawHolder;
		BatchItem item = items.get(position);
		if (thumbnailLoader != null) {
			thumbnailLoader.load(holder.ivThumb, item.uri);
		} else {
			holder.ivThumb.setImageURI(item.uri);
		}
		holder.tvAdjustedBadge.setVisibility(item.individuallyAdjusted ? View.VISIBLE : View.GONE);

		boolean showDelete = position == deletableItemPosition;
		holder.deleteOverlay.setVisibility(showDelete ? View.VISIBLE : View.GONE);
		holder.btnDelete.setVisibility(showDelete ? View.VISIBLE : View.GONE);

		holder.itemView.setOnClickListener(v -> {
			int adapterPosition = holder.getBindingAdapterPosition();
			if (adapterPosition == RecyclerView.NO_POSITION) {
				return;
			}
			if (deletableItemPosition != -1) {
				clearDeletableState();
				return;
			}
			clickListener.onClick(items.get(adapterPosition), adapterPosition);
		});

		holder.itemView.setOnLongClickListener(v -> {
			int adapterPosition = holder.getBindingAdapterPosition();
			if (adapterPosition == RecyclerView.NO_POSITION) {
				return true;
			}
			if (deletableItemPosition == adapterPosition) {
				return true;
			}
			int previous = deletableItemPosition;
			deletableItemPosition = adapterPosition;
			if (previous != -1 && previous < items.size()) {
				notifyItemChanged(previous);
			}
			notifyItemChanged(adapterPosition);
			return true;
		});

		holder.btnDelete.setOnClickListener(v -> {
			int adapterPosition = holder.getBindingAdapterPosition();
			if (adapterPosition == RecyclerView.NO_POSITION) {
				return;
			}
			deletableItemPosition = -1;
			if (deleteClickListener != null) {
				deleteClickListener.onDeleteClick(items.get(adapterPosition), adapterPosition);
			}
		});
	}

	@Override
	public int getItemCount() {
		return items.size() + 1;
	}

	static class ImageViewHolder extends RecyclerView.ViewHolder {
		ImageView ivThumb;
		TextView tvAdjustedBadge;
		View deleteOverlay;
		TextView btnDelete;

		ImageViewHolder(View itemView) {
			super(itemView);
			ivThumb = itemView.findViewById(R.id.ivBatchThumb);
			tvAdjustedBadge = itemView.findViewById(R.id.tvBatchAdjustedBadge);
			deleteOverlay = itemView.findViewById(R.id.viewBatchDeleteOverlay);
			btnDelete = itemView.findViewById(R.id.btnBatchDelete);
		}
	}

	static class AddViewHolder extends RecyclerView.ViewHolder {
		AddViewHolder(View itemView) {
			super(itemView);
		}
	}
}
