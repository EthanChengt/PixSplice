package Pix.Splice;

import android.app.Activity;
import android.app.Dialog;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public final class TemplateDialogs {

	public interface OnTemplateApply {
		void onApply(Template template);
	}

	private TemplateDialogs() {
	}

	public static void showMenu(final Activity activity, final TemplateManager manager,
			final TemplateManager.Mode mode, final int currentWidth, final int currentHeight,
			@Nullable final CropAnchor currentAnchor, final OnTemplateApply onApply) {
		View view = LayoutInflater.from(activity).inflate(R.layout.dialog_template_sheet, null);
		final Dialog sheet = BottomSheetUtil.create(activity, view);

		view.findViewById(R.id.optionAddTemplate).setOnClickListener(v -> {
			sheet.dismiss();
			showAddDialog(activity, manager, currentWidth, currentHeight, currentAnchor);
		});
		view.findViewById(R.id.optionUseTemplate).setOnClickListener(v -> {
			sheet.dismiss();
			showUseDialog(activity, manager, mode, onApply);
		});

		sheet.show();
	}

	private static void showAddDialog(final Activity activity, final TemplateManager manager,
			int currentWidth, int currentHeight, @Nullable CropAnchor currentAnchor) {
		View dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_add_template, null);
		final Dialog sheet = BottomSheetUtil.create(activity, dialogView);

		final EditText etWidth = dialogView.findViewById(R.id.etAddTemplateWidth);
		final EditText etHeight = dialogView.findViewById(R.id.etAddTemplateHeight);
		View anchorGrid = dialogView.findViewById(R.id.anchorPickerInclude);
		View btnCancel = dialogView.findViewById(R.id.btnAddTemplateCancel);
		View btnConfirm = dialogView.findViewById(R.id.btnAddTemplateConfirm);

		final AnchorPickerBinder anchorPicker = new AnchorPickerBinder(anchorGrid);
		if (currentAnchor != null) {
			anchorPicker.setSelectedAnchor(currentAnchor);
		}

		etWidth.setText(currentWidth > 0 ? String.valueOf(currentWidth) : "");
		etHeight.setText(currentHeight > 0 ? String.valueOf(currentHeight) : "");

		etWidth.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_NEXT) {
				etHeight.requestFocus();
				etHeight.setSelection(etHeight.getText().length());
				return true;
			}
			return false;
		});
		etHeight.setOnEditorActionListener((v, actionId, event) -> {
			if (actionId == EditorInfo.IME_ACTION_DONE) {
				UiUtil.hideKeyboard(activity, etHeight);
				etHeight.clearFocus();
				return true;
			}
			return false;
		});

		btnCancel.setOnClickListener(v -> sheet.dismiss());
		btnConfirm.setOnClickListener(v -> {
			Integer width = UiUtil.parsePositiveInt(etWidth.getText().toString());
			Integer height = UiUtil.parsePositiveInt(etHeight.getText().toString());
			if (width == null || height == null) {
				Toast.makeText(activity, R.string.toast_template_size_invalid, Toast.LENGTH_SHORT).show();
				return;
			}
			manager.addTemplate(new Template(width, height, anchorPicker.getSelectedAnchor()));
			Toast.makeText(activity, R.string.toast_template_saved, Toast.LENGTH_SHORT).show();
			sheet.dismiss();
		});

		sheet.show();
	}

	private static void showUseDialog(final Activity activity, final TemplateManager manager,
			final TemplateManager.Mode mode, final OnTemplateApply onApply) {
		View view = LayoutInflater.from(activity).inflate(R.layout.dialog_template_list, null);
		final Dialog sheet = BottomSheetUtil.create(activity, view);

		RecyclerView rv = view.findViewById(R.id.rvTemplateList);
		TextView tvEmpty = view.findViewById(R.id.tvTemplateListEmpty);

		BottomSheetUtil.boundScrollableHeight(activity, rv);
		refreshList(activity, manager, mode, onApply, rv, tvEmpty, sheet);

		sheet.show();
	}

	private static void refreshList(final Activity activity, final TemplateManager manager,
			final TemplateManager.Mode mode, final OnTemplateApply onApply,
			final RecyclerView rv, final TextView tvEmpty, final Dialog sheet) {
		List<Template> templates = manager.getAll();

		if (templates.isEmpty()) {
			rv.setVisibility(View.GONE);
			tvEmpty.setVisibility(View.VISIBLE);
			return;
		}

		rv.setVisibility(View.VISIBLE);
		tvEmpty.setVisibility(View.GONE);
		rv.setLayoutManager(new LinearLayoutManager(activity));
		rv.setEdgeEffectFactory(new BounceEdgeEffectFactory());
		TemplateAdapter adapter = new TemplateAdapter(templates, manager, mode,
				template -> {
					sheet.dismiss();
					onApply.onApply(template);
				},
				template -> {
					manager.deleteTemplate(template.id);
					Toast.makeText(activity, R.string.toast_template_deleted, Toast.LENGTH_SHORT).show();
					refreshList(activity, manager, mode, onApply, rv, tvEmpty, sheet);
				},
				template -> {
					if (manager.isDefault(mode, template.id)) {
						manager.clearDefault(mode, template.id);
						Toast.makeText(activity, R.string.toast_template_default_cleared, Toast.LENGTH_SHORT).show();
					} else {
						manager.setDefault(mode, template.id);
						Toast.makeText(activity, R.string.toast_template_default_set, Toast.LENGTH_SHORT).show();
					}
					refreshList(activity, manager, mode, onApply, rv, tvEmpty, sheet);
				});
		rv.setAdapter(adapter);
	}
}
