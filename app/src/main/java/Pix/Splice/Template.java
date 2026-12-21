package Pix.Splice;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

public class Template {

	public enum Orientation {
		LANDSCAPE, PORTRAIT, SQUARE
	}

	public String id;
	public int width;
	public int height;
	public CropAnchor anchor;

	public Template(int width, int height, CropAnchor anchor) {
		this(UUID.randomUUID().toString(), width, height, anchor);
	}

	public Template(String id, int width, int height, CropAnchor anchor) {
		this.id = id;
		this.width = width;
		this.height = height;
		this.anchor = anchor != null ? anchor : CropAnchor.CENTER;
	}

	public Orientation orientation() {
		if (width == height) {
			return Orientation.SQUARE;
		}
		return width > height ? Orientation.LANDSCAPE : Orientation.PORTRAIT;
	}

	public int orientationLabelResId() {
		switch (orientation()) {
			case LANDSCAPE:
				return R.string.orientation_landscape;
			case PORTRAIT:
				return R.string.orientation_portrait;
			case SQUARE:
			default:
				return R.string.orientation_square;
		}
	}

	public JSONObject toJson() throws JSONException {
		JSONObject obj = new JSONObject();
		obj.put("id", id);
		obj.put("width", width);
		obj.put("height", height);
		obj.put("anchor", anchor.key);
		return obj;
	}

	public static Template fromJson(JSONObject obj) throws JSONException {
		String id = obj.optString("id", null);
		if (id == null || id.isEmpty()) {
			id = UUID.randomUUID().toString();
		}
		CropAnchor anchor = CropAnchor.fromKey(obj.optString("anchor", CropAnchor.CENTER.key));
		return new Template(
				id,
				obj.getInt("width"),
				obj.getInt("height"),
				anchor
		);
	}
}
