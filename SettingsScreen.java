package dev.buildlord.tabs;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * ModMenu'den açılan ayarlar ekranı. Her sekme için bir aç/kapat düğmesi vardır.
 * Sekmeler oyun açılırken kaydedildiği için değişiklikler oyunu yeniden başlatınca geçerli olur.
 */
public final class SettingsScreen extends Screen {
	private final Screen parent;

	public SettingsScreen(Screen parent) {
		super(Component.literal("BuildLord's Tabs - Sekme Ayarları"));
		this.parent = parent;
	}

	private static Component label(TabInfo tab) {
		return Component.literal(tab.shortName() + ": " + (TabConfig.isEnabled(tab.id()) ? "AÇIK" : "KAPALI"));
	}

	@Override
	protected void init() {
		int colW = 150;
		int left = this.width / 2 - colW - 5;
		int right = this.width / 2 + 5;

		Button header = Button.builder(this.title, b -> { })
				.bounds(this.width / 2 - 155, 10, 310, 20).build();
		header.active = false;
		this.addRenderableWidget(header);

		Button notice = Button.builder(Component.literal("Değişiklikler oyunu yeniden başlatınca geçerli olur"), b -> { })
				.bounds(this.width / 2 - 155, 33, 310, 20).build();
		notice.active = false;
		this.addRenderableWidget(notice);

		int count = TabInfo.ALL.size();
		for (int i = 0; i < count; i++) {
			TabInfo tab = TabInfo.ALL.get(i);
			int x = (i % 2 == 0) ? left : right;
			int y = 56 + (i / 2) * 20;
			Button button = Button.builder(label(tab), b -> {
				TabConfig.set(tab.id(), !TabConfig.isEnabled(tab.id()));
				b.setMessage(label(tab));
			}).bounds(x, y, colW, 20).build();
			this.addRenderableWidget(button);
		}

		int rows = (count + 1) / 2;
		int doneY = Math.min(this.height - 26, 56 + rows * 20 + 6);
		this.addRenderableWidget(Button.builder(Component.literal("Kaydet ve Kapat"), b -> this.onClose())
				.bounds(this.width / 2 - 100, doneY, 200, 20).build());
	}

	@Override
	public void onClose() {
		TabConfig.save();
		Minecraft.getInstance().gui.setScreen(this.parent);
	}
}
