package Pix.Splice;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

public class TemplateManager {

	public enum Mode {
		SINGLE, BATCH
	}

	private static final String PREF_NAME = "pinjian_templates";
	private static final String KEY_TEMPLATES = "templates_json";
	private static final String KEY_DEFAULT_SINGLE = "default_template_id_single";
	private static final String KEY_DEFAULT_BATCH = "default_template_id_batch";

	private final SharedPreferences prefs;

	private List<Template> cache;

	public TemplateManager(Context context) {
		prefs = context.getApplicationContext()
				.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
	}

	public List<Template> getAll() {
		if (cache == null) {
			cache = loadFromPrefs();
		}
		return new ArrayList<>(cache);
	}

	private List<Template> loadFromPrefs() {
		List<Template> list = new ArrayList<>();
		String json = prefs.getString(KEY_TEMPLATES, null);
		if (json == null || json.isEmpty()) {
			return list;
		}
		try {
			JSONArray arr = new JSONArray(json);
			for (int i = 0; i < arr.length(); i++) {
				list.add(Template.fromJson(arr.getJSONObject(i)));
			}
		} catch (JSONException e) {
			return new ArrayList<>();
		}
		return list;
	}

	public void addTemplate(Template template) {
		List<Template> all = getAll();
		all.add(template);
		saveAll(all);
	}

	public void deleteTemplate(String templateId) {
		List<Template> all = getAll();
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).id.equals(templateId)) {
				all.remove(i);
				break;
			}
		}
		saveAll(all);

		if (templateId.equals(prefs.getString(KEY_DEFAULT_SINGLE, null))) {
			prefs.edit().remove(KEY_DEFAULT_SINGLE).apply();
		}
		if (templateId.equals(prefs.getString(KEY_DEFAULT_BATCH, null))) {
			prefs.edit().remove(KEY_DEFAULT_BATCH).apply();
		}
	}

	public void setDefault(Mode mode, String templateId) {
		boolean exists = false;
		for (Template t : getAll()) {
			if (t.id.equals(templateId)) {
				exists = true;
				break;
			}
		}
		if (!exists) {
			return;
		}
		prefs.edit().putString(keyForMode(mode), templateId).apply();
	}

	public void clearDefault(Mode mode, String templateId) {
		String key = keyForMode(mode);
		if (templateId.equals(prefs.getString(key, null))) {
			prefs.edit().remove(key).apply();
		}
	}

	public Template getDefault(Mode mode) {
		String defaultId = prefs.getString(keyForMode(mode), null);
		if (defaultId == null) {
			return null;
		}
		for (Template t : getAll()) {
			if (t.id.equals(defaultId)) {
				return t;
			}
		}
		return null;
	}

	public boolean isDefault(Mode mode, String templateId) {
		return templateId.equals(prefs.getString(keyForMode(mode), null));
	}

	private String keyForMode(Mode mode) {
		return mode == Mode.BATCH ? KEY_DEFAULT_BATCH : KEY_DEFAULT_SINGLE;
	}

	private void saveAll(List<Template> list) {
		JSONArray arr = new JSONArray();
		try {
			for (Template t : list) {
				arr.put(t.toJson());
			}
		} catch (JSONException e) {
			return;
		}
		prefs.edit().putString(KEY_TEMPLATES, arr.toString()).apply();
		cache = new ArrayList<>(list);
	}
}
