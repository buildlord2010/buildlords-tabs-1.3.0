package dev.buildlord.tabs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * "BuildLord'un Araçları" - tamamen istemci tarafında çalışan araçlar.
 *
 *  - İşaretleyiciler: 2 köşe seç, alanın kenarları o renkte parçacıklarla çizilir.
 *  - Son Blok Aracı: en son koyduğun bloğun koordinatını (ve kutuysa içindekileri) yazar.
 *  - Doldurma çubukları: işaretli alanı, yan eldeki blokla bir düzlemde doldurur.
 *  - Editör Baltası: WorldEdit benzeri; sol tık 1. köşe, sağ tık 2. köşe, shift/havaya sağ tık paneli açar.
 *  - Doku Araçları: hotbar'daki diğer bloklardan rastgele (veya oranlı) blok koyar.
 *
 * Araçlar sadece creative sekmesinden alınan, özel etiketli (custom_data) eşyalardır.
 */
final class ToolHandler {
	static final String TOOL_KEY = "buildlords_tool";
	private static final String WAND = "wand";

	private ToolHandler() {
	}

	/** Bir alan (iki köşe). */
	private static final class Region {
		BlockPos a;
		BlockPos b;
		long expireTick = -1; // -1: süresiz
	}

	/** Son koyulan blok. */
	private static final class Placed {
		BlockPos pos;
		Block block;
		ItemStack stack;
	}

	private static final Map<String, Region> REGIONS = new LinkedHashMap<>();
	private static final Map<String, ParticleOptions> PARTICLES = new HashMap<>();
	private static String lastRegionColor;
	private static Region highlight;
	private static Placed lastPlaced;
	private static Object levelRef;
	private static long tick;

	// Blok koyma takibi (tick başı / tick sonu karşılaştırması)
	private static BlockPos snapA;
	private static BlockPos snapB;
	private static Block snapBlockA;
	private static Block snapBlockB;
	private static ItemStack snapMain;
	private static ItemStack snapOff;

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> onUseBlock(player, level, hand, hit));
		UseItemCallback.EVENT.register((player, level, hand) -> onUseItem(player, level, hand));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) -> onAttackBlock(player, level, hand, pos));
		ClientTickEvents.START_CLIENT_TICK.register(ToolHandler::onTickStart);
		ClientTickEvents.END_CLIENT_TICK.register(ToolHandler::onTickEnd);
	}

	// ------------------------------------------------------------------ Editör Baltası seçimi (EditorOps kullanır)

	/** Baltayla seçilen iki köşe (ikisi de seçiliyse), yoksa null. */
	static BlockPos[] wandPositions() {
		Region r = REGIONS.get(WAND);
		if (r == null || r.a == null || r.b == null) {
			return null;
		}
		return new BlockPos[]{r.a, r.b};
	}

	static void shiftWand(int dx, int dy, int dz) {
		Region r = REGIONS.get(WAND);
		if (r != null && r.a != null && r.b != null) {
			r.a = r.a.offset(dx, dy, dz);
			r.b = r.b.offset(dx, dy, dz);
		}
	}

	// ------------------------------------------------------------------ olaylar

	private static boolean isLocal(Player player, Level level) {
		return level instanceof ClientLevel && player == Minecraft.getInstance().player;
	}

	private static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (!isLocal(player, level)) {
			return InteractionResult.PASS;
		}
		String tool = toolId(player.getMainHandItem());
		if (tool != null) {
			// Ana elde araç varken yan el de işlem yapmasın (örn. yan eldeki blok yerleşmesin)
			if (hand == InteractionHand.MAIN_HAND) {
				useTool(player, tool, hit);
			}
			return InteractionResult.FAIL; // sunucuya hiçbir şey gönderilmez
		}
		return InteractionResult.PASS;
	}

	private static InteractionResult onUseItem(Player player, Level level, InteractionHand hand) {
		if (!isLocal(player, level)) {
			return InteractionResult.PASS;
		}
		String tool = toolId(player.getMainHandItem());
		if (tool == null) {
			return InteractionResult.PASS;
		}
		if (hand == InteractionHand.MAIN_HAND) {
			useTool(player, tool, null);
		}
		return InteractionResult.FAIL;
	}

	private static InteractionResult onAttackBlock(Player player, Level level, InteractionHand hand, BlockPos pos) {
		if (!isLocal(player, level)) {
			return InteractionResult.PASS;
		}
		String tool = toolId(player.getMainHandItem());
		if (tool != null && tool.equals("wand")) {
			setWandCorner(player, pos, true);
			return InteractionResult.FAIL; // blok kırılmasın
		}
		return InteractionResult.PASS;
	}

	private static void useTool(Player player, String tool, BlockHitResult hit) {
		if (tool.startsWith("marker:")) {
			marker(player, tool.substring("marker:".length()), hit);
		} else if (tool.equals("undo")) {
			showLastPlaced(player);
		} else if (tool.equals("fill_h") || tool.equals("fill_v")) {
			if (hit == null) {
				actionBar(player, "Bir yüzeye (bloğa) sağ tıkla.");
			} else {
				fill(player, tool.equals("fill_h"), hit);
			}
		} else if (tool.equals("wand")) {
			if (hit == null || player.isShiftKeyDown()) {
				Minecraft.getInstance().gui.setScreen(new EditorScreen());
			} else {
				setWandCorner(player, hit.getBlockPos(), false);
			}
		} else if (tool.equals("tex") || tool.equals("texw")) {
			if (hit == null) {
				actionBar(player, "Bir yüzeye (bloğa) sağ tıkla.");
			} else {
				texture(player, hit, tool.equals("texw"));
			}
		}
	}

	// ------------------------------------------------------------------ araç kimliği

	/** Eşya, bizim araçlarımızdan biriyse kimliğini döner (yoksa null). */
	private static String toolId(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (!(path.endsWith("_dye") || path.equals("feather") || path.equals("blaze_rod") || path.equals("stick")
				|| path.equals("wooden_axe") || path.equals("amethyst_shard") || path.equals("prismarine_shard"))) {
			return null;
		}
		JsonElement json = ItemStack.CODEC.encodeStart(JsonOps.INSTANCE, stack).resultOrPartial(m -> { }).orElse(null);
		if (json == null || !json.isJsonObject()) {
			return null;
		}
		JsonObject components = json.getAsJsonObject().getAsJsonObject("components");
		if (components == null) {
			return null;
		}
		JsonElement cd = components.get("minecraft:custom_data");
		if (cd == null || !cd.isJsonObject()) {
			return null;
		}
		JsonElement t = cd.getAsJsonObject().get(TOOL_KEY);
		return (t != null && t.isJsonPrimitive()) ? t.getAsString() : null;
	}

	// ------------------------------------------------------------------ işaretleyici

	private static void marker(Player player, String color, BlockHitResult hit) {
		if (player.isShiftKeyDown()) {
			if (REGIONS.remove(color) != null) {
				actionBar(player, "İşaret kaldırıldı.");
			} else {
				actionBar(player, "Bu renkte işaret yok.");
			}
			return;
		}
		if (hit == null) {
			actionBar(player, "Bir bloğa sağ tıkla (shift + sağ tık: işareti kaldır).");
			return;
		}
		BlockPos pos = hit.getBlockPos();
		Region r = REGIONS.computeIfAbsent(color, k -> new Region());
		if (r.a == null || r.b != null) {
			r.a = pos;
			r.b = null;
			actionBar(player, "1. köşe: " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
		} else {
			r.b = pos;
			int dx = Math.abs(r.a.getX() - pos.getX()) + 1;
			int dy = Math.abs(r.a.getY() - pos.getY()) + 1;
			int dz = Math.abs(r.a.getZ() - pos.getZ()) + 1;
			actionBar(player, "2. köşe: " + pos.getX() + " " + pos.getY() + " " + pos.getZ()
					+ "  |  Alan: " + dx + " x " + dy + " x " + dz + " (" + ((long) dx * dy * dz) + " blok)");
		}
		lastRegionColor = color;
	}

	// ------------------------------------------------------------------ Editör Baltası köşeleri

	private static void setWandCorner(Player player, BlockPos pos, boolean first) {
		Region r = REGIONS.computeIfAbsent(WAND, k -> new Region());
		if (first) {
			r.a = pos;
			actionBar(player, "Balta 1. köşe: " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
		} else {
			r.b = pos;
			actionBar(player, "Balta 2. köşe: " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
		}
		if (r.a != null && r.b != null) {
			int dx = Math.abs(r.a.getX() - r.b.getX()) + 1;
			int dy = Math.abs(r.a.getY() - r.b.getY()) + 1;
			int dz = Math.abs(r.a.getZ() - r.b.getZ()) + 1;
			EditorOps.status = "Alan: " + dx + " x " + dy + " x " + dz + " (" + ((long) dx * dy * dz) + " blok)";
		}
	}

	// ------------------------------------------------------------------ doku araçları

	/** Hotbar'daki (araç olmayan) bloklardan rastgele birini koyar. oranli: soldaki slotlar daha olası. */
	private static void texture(Player player, BlockHitResult hit, boolean weighted) {
		List<String> ids = new ArrayList<>();
		List<Integer> weights = new ArrayList<>();
		int total = 0;
		for (int i = 0; i < 9; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s == null || s.isEmpty() || !(s.getItem() instanceof BlockItem bi) || toolId(s) != null) {
				continue;
			}
			ids.add(BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString());
			int w = weighted ? (9 - i) : 1; // 1. slot en olası, 9. slot en az
			weights.add(w);
			total += w;
		}
		if (ids.isEmpty()) {
			actionBar(player, "Hotbar'a (bu araç dışında) en az bir blok koy.");
			return;
		}
		int pick = ThreadLocalRandom.current().nextInt(total);
		String chosen = ids.get(0);
		for (int i = 0; i < ids.size(); i++) {
			pick -= weights.get(i);
			if (pick < 0) {
				chosen = ids.get(i);
				break;
			}
		}
		BlockPos at = hit.getBlockPos().relative(hit.getDirection());
		Minecraft.getInstance().player.connection.sendCommand("setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + chosen);
	}

	// ------------------------------------------------------------------ son blok

	private static void showLastPlaced(Player player) {
		if (lastPlaced == null) {
			chat(player, Component.literal("Henüz blok koymadın (ya da dünya değişti)."));
			return;
		}
		BlockPos p = lastPlaced.pos;
		chat(player, Component.literal("Son koyduğun blok: ").append(lastPlaced.block.getName())
				.append(Component.literal("  (" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")")));

		Component contents = lastPlaced.stack == null ? null : describeContents(lastPlaced.stack);
		if (contents != null) {
			chat(player, Component.literal("İçindekiler: ").append(contents));
		}

		Region h = new Region();
		h.a = p;
		h.b = p;
		h.expireTick = tick + 200; // 10 saniye boyunca beyaz çerçeveyle göster
		highlight = h;
	}

	/** Kutu/çanta gibi eşyaların içindekileri döner (yoksa null). */
	private static Component describeContents(ItemStack stack) {
		JsonElement json = ItemStack.CODEC.encodeStart(JsonOps.INSTANCE, stack).resultOrPartial(m -> { }).orElse(null);
		if (json == null || !json.isJsonObject()) {
			return null;
		}
		JsonObject components = json.getAsJsonObject().getAsJsonObject("components");
		if (components == null) {
			return null;
		}
		List<JsonObject> items = new ArrayList<>();
		JsonElement container = components.get("minecraft:container");
		if (container != null && container.isJsonArray()) {
			for (JsonElement e : container.getAsJsonArray()) {
				if (e.isJsonObject() && e.getAsJsonObject().has("item")) {
					items.add(e.getAsJsonObject().getAsJsonObject("item"));
				}
			}
		}
		JsonElement bundle = components.get("minecraft:bundle_contents");
		if (bundle != null && bundle.isJsonArray()) {
			for (JsonElement e : bundle.getAsJsonArray()) {
				if (e.isJsonObject()) {
					items.add(e.getAsJsonObject());
				}
			}
		}
		if (items.isEmpty()) {
			return null;
		}
		MutableComponent out = Component.empty();
		boolean first = true;
		for (JsonObject item : items) {
			ItemStack s = ItemStack.CODEC.parse(JsonOps.INSTANCE, item).resultOrPartial(m -> { }).orElse(null);
			if (s == null || s.isEmpty()) {
				continue;
			}
			if (!first) {
				out.append(Component.literal(", "));
			}
			out.append(Component.literal(s.getCount() + "x ")).append(s.getHoverName());
			first = false;
		}
		return first ? null : out;
	}

	// ------------------------------------------------------------------ doldurma

	private static void fill(Player player, boolean horizontal, BlockHitResult hit) {
		Region r = lastRegionColor == null ? null : REGIONS.get(lastRegionColor);
		if (r == null || r.a == null || r.b == null) {
			actionBar(player, "Önce bir işaretleyici ile iki köşe seçerek alan belirle.");
			return;
		}
		ItemStack off = player.getOffhandItem();
		if (!(off.getItem() instanceof BlockItem bi)) {
			actionBar(player, "Doldurmak istediğin bloğu yan eline al.");
			return;
		}
		String blockId = BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString();

		// Düzlem: tıklanan yüzün hemen önündeki katman (iki blok arasındaki yüzey)
		BlockPos layer = hit.getBlockPos().relative(hit.getDirection());
		int minX = Math.min(r.a.getX(), r.b.getX());
		int maxX = Math.max(r.a.getX(), r.b.getX());
		int minY = Math.min(r.a.getY(), r.b.getY());
		int maxY = Math.max(r.a.getY(), r.b.getY());
		int minZ = Math.min(r.a.getZ(), r.b.getZ());
		int maxZ = Math.max(r.a.getZ(), r.b.getZ());

		int x1 = minX, y1 = minY, z1 = minZ, x2 = maxX, y2 = maxY, z2 = maxZ;
		if (horizontal) {
			y1 = layer.getY();
			y2 = layer.getY();
		} else {
			Direction.Axis axis = hit.getDirection().getAxis().isHorizontal()
					? hit.getDirection().getAxis()
					: player.getDirection().getAxis();
			if (axis == Direction.Axis.X) {
				x1 = layer.getX();
				x2 = layer.getX();
			} else {
				z1 = layer.getZ();
				z2 = layer.getZ();
			}
		}

		long volume = (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
		sendFill(x1, y1, z1, x2, y2, z2, blockId);
		actionBar(player, "Dolduruluyor: " + volume + " blok (" + blockId + ")");
	}

	/** /fill en fazla 32768 blok doldurur; büyük alanları ikiye bölerek gönderir. */
	private static void sendFill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
		long dx = x2 - x1 + 1L;
		long dy = y2 - y1 + 1L;
		long dz = z2 - z1 + 1L;
		if (dx * dy * dz > 32768L) {
			if (dx >= dy && dx >= dz) {
				int mid = x1 + (int) (dx / 2) - 1;
				sendFill(x1, y1, z1, mid, y2, z2, block);
				sendFill(mid + 1, y1, z1, x2, y2, z2, block);
			} else if (dy >= dz) {
				int mid = y1 + (int) (dy / 2) - 1;
				sendFill(x1, y1, z1, x2, mid, z2, block);
				sendFill(x1, mid + 1, z1, x2, y2, z2, block);
			} else {
				int mid = z1 + (int) (dz / 2) - 1;
				sendFill(x1, y1, z1, x2, y2, mid, block);
				sendFill(x1, y1, mid + 1, x2, y2, z2, block);
			}
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.connection.sendCommand("fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " " + block);
		}
	}

	// ------------------------------------------------------------------ tick: blok takibi ve parçacıklar

	private static void resetIfLevelChanged(Minecraft mc) {
		if (levelRef != mc.level) {          // dünya değişti: her şeyi sıfırla
			levelRef = mc.level;
			REGIONS.clear();
			lastRegionColor = null;
			highlight = null;
			lastPlaced = null;
			snapA = null;
			EditorOps.reset();
		}
	}

	/** Tick başında: bakılan blokların durumunu ve eldeki eşyaları kaydet. */
	private static void onTickStart(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		resetIfLevelChanged(mc);
		snapA = null;
		if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			snapA = hit.getBlockPos();
			snapB = snapA.relative(hit.getDirection());
			snapBlockA = mc.level.getBlockState(snapA).getBlock();
			snapBlockB = mc.level.getBlockState(snapB).getBlock();
			snapMain = mc.player.getMainHandItem().copy();
			snapOff = mc.player.getOffhandItem().copy();
		}
	}

	/** Tick sonunda: aynı tick içinde bakılan yerde yeni bir blok belirdiyse "son blok" odur. */
	private static void onTickEnd(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		tick++;
		EditorOps.tick(mc);

		if (snapA != null) {
			BlockState nowB = mc.level.getBlockState(snapB);
			BlockState nowA = mc.level.getBlockState(snapA);
			BlockPos found = null;
			Block block = null;
			if (nowB.getBlock() != snapBlockB && !nowB.isAir()) {
				found = snapB;
				block = nowB.getBlock();
			} else if (nowA.getBlock() != snapBlockA && !nowA.isAir()) {
				found = snapA;
				block = nowA.getBlock();
			}
			if (found != null) {
				Placed placed = new Placed();
				placed.pos = found;
				placed.block = block;
				placed.stack = matchingStack(block);
				lastPlaced = placed;
			}
			snapA = null;
		}

		if (tick % 5 != 0) {
			return;
		}
		for (Map.Entry<String, Region> e : REGIONS.entrySet()) {
			Region r = e.getValue();
			if (r.a == null) {
				continue;
			}
			drawRegion(mc, r, particleFor(e.getKey()));
		}
		if (highlight != null) {
			if (tick > highlight.expireTick) {
				highlight = null;
			} else {
				drawRegion(mc, highlight, particleFor("white"));
			}
		}
	}

	/** Eldeki eşya, koyulan bloğun eşyasıysa onu döner (şulker kutusu içeriği için). */
	private static ItemStack matchingStack(Block block) {
		String blockPath = BuiltInRegistries.BLOCK.getKey(block).getPath();
		for (ItemStack s : new ItemStack[]{snapMain, snapOff}) {
			if (s != null && !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals(blockPath)) {
				return s;
			}
		}
		return null;
	}

	private static void drawRegion(Minecraft mc, Region r, ParticleOptions particle) {
		BlockPos b = r.b != null ? r.b : r.a;
		double x1 = Math.min(r.a.getX(), b.getX());
		double y1 = Math.min(r.a.getY(), b.getY());
		double z1 = Math.min(r.a.getZ(), b.getZ());
		double x2 = Math.max(r.a.getX(), b.getX()) + 1;
		double y2 = Math.max(r.a.getY(), b.getY()) + 1;
		double z2 = Math.max(r.a.getZ(), b.getZ()) + 1;

		// 12 kenar
		for (double y : new double[]{y1, y2}) {
			for (double z : new double[]{z1, z2}) {
				line(mc, particle, x1, y, z, x2, y, z);
			}
		}
		for (double x : new double[]{x1, x2}) {
			for (double z : new double[]{z1, z2}) {
				line(mc, particle, x, y1, z, x, y2, z);
			}
		}
		for (double x : new double[]{x1, x2}) {
			for (double y : new double[]{y1, y2}) {
				line(mc, particle, x, y, z1, x, y, z2);
			}
		}
	}

	private static void line(Minecraft mc, ParticleOptions particle,
							 double x1, double y1, double z1, double x2, double y2, double z2) {
		double len = Math.abs(x2 - x1) + Math.abs(y2 - y1) + Math.abs(z2 - z1);
		int n = (int) Math.min(96, Math.max(1, Math.ceil(len)));
		for (int i = 0; i <= n; i++) {
			double t = (double) i / n;
			double x = x1 + (x2 - x1) * t;
			double y = y1 + (y2 - y1) * t;
			double z = z1 + (z2 - z1) * t;
			double ddx = x - mc.player.getX();
			double ddy = y - mc.player.getY();
			double ddz = z - mc.player.getZ();
			if (ddx * ddx + ddy * ddy + ddz * ddz > 48 * 48) {
				continue; // çok uzaktaki parçacıkları çizme
			}
			mc.level.addParticle(particle, x, y, z, 0.0, 0.0, 0.0);
		}
	}

	private static ParticleOptions particleFor(String color) {
		return PARTICLES.computeIfAbsent(color, c -> {
			int rgb = c.equals(WAND) ? 0xFFAA00 : 0xFFFFFF;
			for (Object[] row : ToolDefs.COLORS) {
				if (row[0].equals(c)) {
					rgb = (Integer) row[2];
				}
			}
			JsonObject o = new JsonObject();
			o.addProperty("type", "minecraft:dust");
			JsonArray rgbArray = new JsonArray();
			rgbArray.add(((rgb >> 16) & 255) / 255.0f);
			rgbArray.add(((rgb >> 8) & 255) / 255.0f);
			rgbArray.add((rgb & 255) / 255.0f);
			o.add("color", rgbArray);
			o.addProperty("scale", 1.0f);
			return ParticleTypes.CODEC.parse(JsonOps.INSTANCE, o)
					.resultOrPartial(m -> BuildLordsTabs.LOG.warn("Parçacık oluşturulamadı: {}", m))
					.orElse(ParticleTypes.END_ROD);
		});
	}

	// ------------------------------------------------------------------ mesajlar

	private static void actionBar(Player player, String text) {
		player.sendOverlayMessage(Component.literal(text));
	}

	private static void chat(Player player, Component text) {
		player.sendSystemMessage(text);
	}
}
