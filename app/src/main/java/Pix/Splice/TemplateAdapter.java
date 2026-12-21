package Pix.Splice;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class TemplateAdapter extends RecyclerView.Adapter<TemplateAdapter.ViewHolder> {

	public interface OnTemplateClickListener {
		void onClick(Template template);
	}

	public interface OnTemplateLongClickListener {
		void onLongClick(Template template);
	}

	public interface OnTemplateDefaultToggleListener {
		void onToggleDefault(Template template);
	}

	private final List<Template> templates;
	private final TemplateManager templateManager;
	private final TemplateManager.Mode mode;
	private final OnTemplateClickListener clickListener;
	private final OnTemplateLongClickListener longClickListener;
	private final OnTemplateDefaultToggleListener defaultToggleListener;

	public TemplateAdapter(List<Template> templates,
							TemplateManager templateManager,
							TemplateManager.Mode mode,
							OnTemplateClickListener clickListener,
							OnTemplateLongClickListener longClickListener,
							OnTemplateDefaultToggleListener defaultToggleListener) {
		this.templates = templates;
		this.templateManager = templateManager;
		this.mode = mode;
		this.clickListener = clickListener;
		this.longClickListener = longClickListener;
		this.defaultToggleListener = defaultToggleListener;
	}

	@NonNull
	@Override
	public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		View view = LayoutInflater.from(parent.getContext())
				.inflate(R.layout.item_template, parent, false);
		return new ViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
		Template template = templates.get(position);
		android.content.Context context = holder.itemView.getContext();

		holder.tvSize.setText(context.getString(R.string.size_format, template.width, template.height));
		holder.tvOrientation.setText(template.orientationLabelResId());
		holder.tvAnchorHint.setText(context.getString(template.anchor.labelResId()));

		boolean isDefaultForMode = templateManager.isDefault(mode, template.id);
		holder.btnDefaultToggle.setSelected(isDefaultForMode);
		holder.btnDefaultToggle.setText(isDefaultForMode
				? R.string.template_default_flag
				: R.string.template_set_default_action);

		holder.itemView.setOnClickListener(v -> clickListener.onClick(template));
		holder.itemView.setOnLongClickListener(v -> {
			longClickListener.onLongClick(template);
			return true;
		});
		holder.btnDefaultToggle.setOnClickListener(v -> defaultToggleListener.onToggleDefault(template));
	}

	@Override
	public int getItemCount() {
		return templates.size();
	}

	static class ViewHolder extends RecyclerView.ViewHolder {
		TextView tvSize;
		TextView tvOrientation;
		TextView tvAnchorHint;
		TextView btnDefaultToggle;

		ViewHolder(View itemView) {
			super(itemView);
			tvSize = itemView.findViewById(R.id.tvTemplateSize);
			tvOrientation = itemView.findViewById(R.id.tvTemplateOrientation);
			tvAnchorHint = itemView.findViewById(R.id.tvTemplateAnchorHint);
			btnDefaultToggle = itemView.findViewById(R.id.btnTemplateDefaultToggle);
		}
	}
}
