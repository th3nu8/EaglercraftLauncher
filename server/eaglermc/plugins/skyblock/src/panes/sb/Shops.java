package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** NPC shops: buy from the list, sell anything by clicking it in your inventory. */
public final class Shops {
    private Shops() {}

    static final Map<String, Object[]> SHOPS = new LinkedHashMap<>();
    static void shop(String id, String title, Object... idPrice) { SHOPS.put(id, new Object[]{title, idPrice}); }

    static {
        shop("farm", "Farm Merchant", "SEEDS", 3, "WHEAT", 7, "CARROT_ITEM", 7, "POTATO_ITEM", 7, "MELON_SEEDS", 10, "PUMPKIN_SEEDS", 10, "SUGAR_CANE", 8, "CACTUS", 8,
                "INK_SACK:3", 15, "RED_MUSHROOM", 12, "BROWN_MUSHROOM", 12, "NETHER_STALK", 10, "INK_SACK:15", 5, "WOOD_HOE", 10, "BASIC_WHEAT_HOE", 500, "BASIC_CARROT_HOE", 500,
                "BASIC_POTATO_HOE", 500, "FARMHAND_HELMET", 300, "FARMHAND_CHESTPLATE", 500, "FARMHAND_LEGGINGS", 450, "FARMHAND_BOOTS", 250);
        shop("mine", "Mine Merchant", "COAL", 8, "COBBLESTONE", 3, "GRAVEL", 6, "TORCH", 1, "LADDER", 2, "WOOD_PICKAXE", 12, "ROOKIE_PICKAXE", 100, "PROSPECTORS_PICKAXE", 1000,
                "ROOKIE_SHOVEL", 100, "PROSPECTOR_HELMET", 300, "PROSPECTOR_CHESTPLATE", 500, "PROSPECTOR_LEGGINGS", 450, "PROSPECTOR_BOOTS", 250);
        shop("lumber", "Lumber Merchant", "SAPLING", 5, "SAPLING:1", 5, "SAPLING:2", 5, "SAPLING:3", 5, "SAPLING:4", 5, "SAPLING:5", 5, "LOG", 5, "WOOD_AXE", 12,
                "ROOKIE_AXE", 120, "WOODCUTTERS_AXE", 1200, "WOODSMAN_HELMET", 300, "WOODSMAN_CHESTPLATE", 500, "WOODSMAN_LEGGINGS", 450, "WOODSMAN_BOOTS", 250);
        shop("weapons", "Weaponsmith", "ROTTING_SWORD", 100, "BONECARVED_SWORD", 150, "OAKHEART_SWORD", 150, "IRON_SWORD", 200, "BOW", 100, "ARROW", 5,
                "ROTTING_WAND", 300, "OAKHEART_STAFF", 400, "BONECARVED_SHORTBOW", 300, "SILKWEAVE_SABER", 900, "QUARRY_CLEAVER", 1100, "THORNWOOD_RAPIER", 1000);
        shop("armor", "Armorsmith", "RUGGED_LEATHER_HELMET", 80, "RUGGED_LEATHER_CHESTPLATE", 130, "RUGGED_LEATHER_LEGGINGS", 110, "RUGGED_LEATHER_BOOTS", 70,
                "KNIGHTS_HELMET", 400, "KNIGHTS_CHESTPLATE", 650, "KNIGHTS_LEGGINGS", 550, "KNIGHTS_BOOTS", 350,
                "BONEWARDEN_HELMET", 600, "BONEWARDEN_CHESTPLATE", 900, "BONEWARDEN_LEGGINGS", 800, "BONEWARDEN_BOOTS", 500);
        shop("adventurer", "Adventurer", "ROTTEN_FLESH", 8, "BONE", 8, "STRING", 10, "SPIDER_EYE", 12, "SULPHUR", 10, "ENDER_PEARL", 25, "ARROW", 4,
                "ZOMBIE_TALISMAN", 500, "SPIDER_TALISMAN", 500, "SPEED_TALISMAN", 1000, "FEATHER_TALISMAN", 800, "IRON_TALISMAN", 800);
        shop("fish", "Fish Merchant", "ROOKIE_ROD", 100, "SPONGE_ROD", 1500, "RAW_FISH", 20, "RAW_FISH:1", 30, "WATER_LILY", 20, "SPONGE", 100, "PRISMARINE_SHARD", 20,
                "ANGLER_HELMET", 300, "ANGLER_CHESTPLATE", 500, "ANGLER_LEGGINGS", 450, "ANGLER_BOOTS", 250, "FISHERMAN_TALISMAN", 1500);
        shop("alchemist", "Alchemist", "GLASS_BOTTLE", 6, "NETHER_STALK", 10, "SUGAR", 4, "BREWING_STAND_ITEM", 500,
                "STRENGTH_POTION_1", 200, "SPEED_POTION_1", 200, "MANA_POTION_1", 250, "REGENERATION_POTION_1", 250, "CRITICAL_POTION_1", 300, "RESISTANCE_POTION_1", 250,
                "STRENGTH_POTION_2", 700, "SPEED_POTION_2", 700, "MANA_POTION_2", 800, "SPELUNKER_POTION_1", 300, "HARVEST_POTION_1", 300, "FISHING_POTION_1", 300);
        shop("builder", "Builder", "GLASS", 5, "WOOL", 4, "WOOL:14", 4, "WOOL:11", 4, "WOOL:5", 4, "WOOL:4", 4, "SMOOTH_BRICK", 5, "WOOD", 4, "WOOD:1", 4, "WOOD:2", 4,
                "BRICK", 6, "QUARTZ_BLOCK", 25, "SANDSTONE", 4, "STONE", 3, "DIRT", 1, "GRASS", 5, "SAND", 3, "GLOWSTONE", 30, "SEA_LANTERN", 60, "FENCE", 3, "TORCH", 1,
                "LADDER", 2, "CHEST", 20, "FURNACE", 15, "WORKBENCH", 8, "ENCHANTMENT_TABLE", 2000, "ANVIL", 1000, "BOOKSHELF", 50, "WATER_BUCKET", 30, "LAVA_BUCKET", 50,
                "BED", 50, "FLOWER_POT_ITEM", 10, "HOPPER", 100);
        shop("library", "Library", "BOOK", 20, "EXPERIENCE_BOTTLE", 30, "GRAND_EXPERIENCE_BOTTLE", 2000, "BOOK_SHARPNESS_1", 100, "BOOK_SHARPNESS_2", 250, "BOOK_PROTECTION_1", 100,
                "BOOK_PROTECTION_2", 250, "BOOK_GROWTH_1", 100, "BOOK_EFFICIENCY_1", 80, "BOOK_EFFICIENCY_2", 200, "BOOK_POWER_1", 100, "BOOK_SMITE_1", 80, "BOOK_BANE_1", 80,
                "BOOK_CRITICAL_1", 200, "BOOK_LOOTING_1", 300, "BOOK_FORTUNE_1", 300, "BOOK_HARVESTING_1", 200, "BOOK_ANGLER_1", 200, "BOOK_LURE_1", 150, "BOOK_TIMBER_1", 200);
        shop("pets", "Pet Shop", "PET_RABBIT_COMMON", 5000, "PET_CHICKEN_COMMON", 5000, "PET_PIG_COMMON", 5000, "PET_SHEEP_COMMON", 6000, "PET_BAT_COMMON", 8000,
                "PET_SILVERFISH_COMMON", 8000, "PET_SQUID_COMMON", 8000, "PET_OCELOT_UNCOMMON", 25000, "PET_WOLF_UNCOMMON", 30000, "PET_HORSE_UNCOMMON", 30000, "PET_COW_COMMON", 5000);
        shop("cookie", "Confectioner", "BOOSTER_COOKIE", 2500000, "GOD_POTION", 3000000, "COOKIE", 5, "CAKE", 50, "RECOMBOBULATOR_3000", 6000000, "HOT_POTATO_BOOK", 90000);
        shop("gold", "Gold Forger", "GOLD_INGOT", 10, "GOLDEN_APPLE", 120, "GOLDEN_CARROT", 60, "GILDED_SWORD", 1600, "GILDED_PICKAXE", 2400, "MINER_TALISMAN", 1500);
        shop("deep", "Deep Walker", "TORCH", 1, "LADDER", 2, "STONEBREAKER_PICKAXE", 6000, "SPELUNKER_POTION_2", 900, "HASTE_POTION_1", 400, "HASTE_TALISMAN", 2500);
        shop("grave", "Gravekeeper", "ROTTEN_FLESH", 8, "BONE", 8, "ZOMBIE_TALISMAN", 500, "ZOMBIE_KNIGHT_HELMET", 500, "ZOMBIE_KNIGHT_CHESTPLATE", 800, "ZOMBIE_KNIGHT_LEGGINGS", 700, "ZOMBIE_KNIGHT_BOOTS", 400);
        shop("fortress", "Fire Warden", "BLAZE_ROD", 30, "MAGMA_CREAM", 30, "NETHER_STALK", 10, "SOUL_SAND", 6, "EMBER_SWORD", 9000);
        shop("end", "Void Seeker", "ENDER_PEARL", 25, "ENDER_STONE", 5, "OBSIDIAN", 40, "EYE_OF_ENDER", 60, "ENDER_SHROUD_HELMET", 12000, "ENDER_SHROUD_CHESTPLATE", 20000,
                "ENDER_SHROUD_LEGGINGS", 17000, "ENDER_SHROUD_BOOTS", 9000, "ENDER_TALISMAN", 6000);
    }

    public static double sellPrice(ItemStack it) {
        String id = Inst.id(it);
        ItemDef d = Items.get(id);
        double each = d == null ? 1 : Math.max(1, d.price);
        Profile.PetData pd = null;
        return each * it.getAmount();
    }

    public static void open(Player p, String id) {
        Object[] s = SHOPS.get(id);
        if (s == null) return;
        Object[] list = (Object[]) s[1];
        Gui g = new Gui((String) s[0], 6);
        int slot = 10;
        for (int i = 0; i < list.length; i += 2) {
            String item = (String) list[i]; int price = (Integer) list[i + 1];
            if (price <= 0) continue;
            if (slot % 9 == 8) slot += 2;
            if (slot > 43) break;
            ItemStack shown = Items.make(item, 1);
            ItemMeta im = shown.getItemMeta();
            List<String> lore = im.hasLore() ? new ArrayList<>(im.getLore()) : new ArrayList<>();
            lore.add(""); lore.add(ChatColor.GRAY + "Cost"); lore.add(ChatColor.GOLD + U.n(price) + " Coins"); lore.add("");
            lore.add(ChatColor.YELLOW + "Click to buy!" + (shown.getMaxStackSize() > 1 ? ChatColor.GRAY + " Shift-click for 64." : ""));
            im.setLore(lore); shown.setItemMeta(im);
            g.set(slot++, shown, e -> {
                int n = e.isShiftClick() && shown.getMaxStackSize() > 1 ? 64 : 1;
                Profile pr = Data.get(p);
                if (pr.purse < (double) price * n) { U.no(p, "You don't have enough coins."); return; }
                if (U.countFree(p) == 0) { U.no(p, "Your inventory is full."); return; }
                pr.purse -= (double) price * n;
                Gui.give(p, Items.make(item, n));
                U.ding(p);
                p.sendMessage(ChatColor.GREEN + "You bought " + n + "x " + Items.make(item, 1).getItemMeta().getDisplayName() + ChatColor.GREEN + " for " + ChatColor.GOLD + U.n((double) price * n) + " coins" + ChatColor.GREEN + ".");
                Quests.event(p, "BUY", item, n);
            });
        }
        g.set(49, U.icon(Material.HOPPER, "&aSell Items", "&7Click items in your inventory", "&7to sell them here."));
        g.close(53);
        g.bottom = e -> {
            ItemStack it = e.getCurrentItem();
            if (it == null || it.getType() == Material.AIR) return;
            Inst x = Inst.of(it);
            if (x != null && x.def() != null && (x.def().cat == ItemDef.Cat.PET || x.def().cat.gear() && x.def().rarity.ordinal() >= Rarity.EPIC.ordinal())) {
                if (!e.isShiftClick()) { p.sendMessage(ChatColor.RED + "That's valuable! Shift-click to sell it anyway."); return; }
            }
            double v = sellPrice(it);
            Data.get(p).purse += v;
            p.sendMessage(ChatColor.GREEN + "You sold " + it.getAmount() + "x " + (it.getItemMeta() != null && it.getItemMeta().hasDisplayName() ? it.getItemMeta().getDisplayName() : U.title(it.getType().name())) + ChatColor.GREEN + " for " + ChatColor.GOLD + U.n(v) + " coins" + ChatColor.GREEN + ".");
            e.setCurrentItem(null);
            U.ding(p);
            Quests.event(p, "SELL", "*", 1);
        };
        g.border();
        g.fill();
        g.open(p);
    }
}
