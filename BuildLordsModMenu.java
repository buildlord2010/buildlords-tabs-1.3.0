package dev.buildlord.tabs;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu'deki "Ayarlar" düğmesini ayarlar ekranına bağlar. ModMenu yoksa bu sınıf hiç yüklenmez. */
public final class BuildLordsModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SettingsScreen::new;
	}
}
