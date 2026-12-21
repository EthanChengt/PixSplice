package Pix.Splice;

import android.view.View;

public class AnchorPickerBinder {

	public interface OnAnchorSelectedListener {
		void onAnchorSelected(CropAnchor anchor);
	}

	private final View[] cells = new View[9];
	private CropAnchor selectedAnchor = CropAnchor.CENTER;
	private OnAnchorSelectedListener selectionListener;

	public AnchorPickerBinder(View pickerRoot) {
		cells[0] = pickerRoot.findViewById(R.id.anchorTopLeft);
		cells[1] = pickerRoot.findViewById(R.id.anchorTopCenter);
		cells[2] = pickerRoot.findViewById(R.id.anchorTopRight);
		cells[3] = pickerRoot.findViewById(R.id.anchorCenterLeft);
		cells[4] = pickerRoot.findViewById(R.id.anchorCenter);
		cells[5] = pickerRoot.findViewById(R.id.anchorCenterRight);
		cells[6] = pickerRoot.findViewById(R.id.anchorBottomLeft);
		cells[7] = pickerRoot.findViewById(R.id.anchorBottomCenter);
		cells[8] = pickerRoot.findViewById(R.id.anchorBottomRight);

		CropAnchor[] order = CropAnchor.gridOrder();
		for (int i = 0; i < cells.length; i++) {
			CropAnchor anchor = order[i];
			cells[i].setOnClickListener(v -> {
				setSelectedAnchor(anchor);
				if (selectionListener != null) {
					selectionListener.onAnchorSelected(anchor);
				}
			});
		}

		setSelectedAnchor(CropAnchor.CENTER);
	}

	public void setOnAnchorSelectedListener(OnAnchorSelectedListener listener) {
		this.selectionListener = listener;
	}

	public void setSelectedAnchor(CropAnchor anchor) {
		this.selectedAnchor = anchor;
		CropAnchor[] order = CropAnchor.gridOrder();
		for (int i = 0; i < cells.length; i++) {
			cells[i].setSelected(order[i] == anchor);
		}
	}

	public CropAnchor getSelectedAnchor() {
		return selectedAnchor;
	}
}
