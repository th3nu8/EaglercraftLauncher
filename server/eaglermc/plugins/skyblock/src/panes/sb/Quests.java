package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Quest chains from NPCs, plus three daily quests. Objectives: COLLECT (collection), BREAK, KILL (mob id or
 * family:x), SKILL (level), CRAFT, TALK, VISIT (zone), MINION, BAZAAR, AUCTION, SLAYER, DUNGEON, FISH, ENCHANT,
 * REFORGE, PET, DEPOSIT, SOULS, BUY, SELL.
 */
public final class Quests {
    private Quests() {}

    public static final class Q {
        public final String id, giver, title, type, target, pre; public final int amount; public final String reward; public final String[] say;
        Q(String id, String giver, String title, String obj, String reward, String pre, String[] say) {
            this.id = id; this.giver = giver; this.title = title; this.reward = reward; this.pre = pre; this.say = say;
            String[] o = obj.split(":");
            type = o[0]; target = o.length > 2 ? obj.substring(o[0].length() + 1, obj.lastIndexOf(':')) : "*"; amount = Integer.parseInt(o[o.length - 1]);
        }
        public String objective() {
            String t = target.equals("*") ? "" : nice(type, target);
            switch (type) {
                case "COLLECT": return "Collect " + amount + " " + t;
                case "BREAK": return "Gather " + amount + " " + t;
                case "KILL": return "Kill " + amount + " " + t + (amount > 1 && !t.endsWith("s") ? "s" : "");
                case "SKILL": return "Reach " + U.title(target) + " level " + amount;
                case "CRAFT": return "Craft " + (target.equals("*") ? amount + " items" : t);
                case "TALK": return "Talk to " + t;
                case "VISIT": return "Visit " + (target.equals("*") ? "somewhere new" : target);
                case "MINION": return "Place a minion on your island";
                case "BAZAAR": return "Buy or sell on the Bazaar";
                case "AUCTION": return "Create an auction";
                case "SLAYER": return "Defeat a " + Reqs.slayerName(target) + " slayer boss";
                case "DUNGEON": return "Complete Floor " + target + " of the Catacombs";
                case "FISH": return "Catch " + amount + " fish";
                case "ENCHANT": return "Enchant an item";
                case "REFORGE": return "Reforge an item";
                case "PET": return "Summon a pet";
                case "DEPOSIT": return "Deposit " + U.sh(amount) + " coins in the bank";
                case "SOULS": return "Find " + amount + " Fairy Souls";
                case "BUY": return "Buy something from a shop";
                case "SELL": return "Sell an item to a shop";
                default: return type;
            }
        }
    }

    static String nice(String type, String target) {
        if (type.equals("KILL")) { if (target.startsWith("family:")) return U.title(target.substring(7)) + " mob"; Mobs.Def d = Mobs.DEFS.get(target); return d == null ? target : d.name; }
        if (type.equals("TALK")) { Npcs.Npc n = Npcs.ALL.get(target); return n == null ? target : n.name; }
        ItemDef d = Items.get(target);
        return d != null ? d.name : U.title(target);
    }

    public static final Map<String, Q> ALL = new LinkedHashMap<>();
    static final List<Q> DAILY = new ArrayList<>();

    static void q(String id, String giver, String title, String obj, String reward, String pre, String... say) {
        Q x = new Q(id, giver, title, obj, reward, pre, say);
        if (giver.equals("daily")) DAILY.add(x); else ALL.put(id, x);
    }

    static {
        // the guide: a tour of SkyBlock
        q("g1", "guide", "Welcome to SkyBlock", "BREAK:LOG:10", "coins:100;item:ROOKIE_AXE:1", null, "Welcome! This is the Village. Your island is where you build; the hub is where you gather, fight and trade.", "Start by chopping some wood. The Forest has plenty, or punch the tree on your island.");
        q("g2", "guide", "Getting Crafty", "CRAFT:*:1", "coins:150;xp:FARMING:50", "g1", "Great! Any crafting table opens the SkyBlock recipes too. Collect more of a resource to unlock more recipes.", "Craft anything at all and come back.");
        q("g3", "guide", "Hard Workers", "MINION:*:1", "coins:300;item:WHEAT_MINION_1:1", "g2", "Minions work your island while you're away. You found one in your starter chest.", "Place it on your island with right click.");
        q("g4", "guide", "Shopkeeping", "SELL:*:1", "coins:200", "g3", "Every merchant buys what you don't need. Open a shop and click an item in your inventory to sell it.");
        q("g5", "guide", "The Bank", "DEPOSIT:*:500", "coins:500", "g4", "Coins in your purse are lost when you die out in the world. Coins in the bank are safe and earn interest.", "Deposit 500 coins with Banker Mara.");
        q("g6", "guide", "Fairy Hunter", "SOULS:*:5", "coins:1000;item:SPEED_TALISMAN:1", "g5", "Fairy Souls are hidden all over the hub. Look for sparkles!", "Find five of them. Willow the Fairy trades them for permanent stats.");
        q("g7", "guide", "Into the Graveyard", "KILL:zombie:10", "coins:500;xp:COMBAT:100", "g6", "Time to fight. Warp to the Graveyard from the warp hall at the north end of the Village.");
        q("g8", "guide", "A Trader's Life", "BAZAAR:*:1", "coins:1000", "g7", "The Bazaar Agent buys and sells resources at market prices. Try it!");
        q("g9", "guide", "Going Once...", "AUCTION:*:1", "coins:1500", "g8", "The Auction Master sells unique gear. Put something up for auction.");
        q("g10", "guide", "Into the Catacombs", "DUNGEON:1:1", "coins:5000;item:CRYPTKEEPER_SWORD:1", "g9", "You're ready for the Catacombs. Talk to Gatekeeper Morrow by the dark arch and clear Floor 1.");
        // farmer
        q("f1", "farmer", "Wheat Harvest", "COLLECT:WHEAT:64", "coins:200;item:SEEDS:32", null, "Howdy! The fields grow back by themselves. Bring in some wheat for me.");
        q("f2", "farmer", "Carrots and Taters", "COLLECT:CARROT_ITEM:128", "coins:300;xp:FARMING:150", "f1", "Now carrots. The middle field.");
        q("f3", "farmer", "Potato Season", "COLLECT:POTATO_ITEM:128", "coins:300;xp:FARMING:150", "f2", "And potatoes, the far field.");
        q("f4", "farmer", "Gourd Glory", "COLLECT:PUMPKIN:64", "coins:500;item:BASIC_PUMPKIN_HOE:1", "f3", "Pumpkins grow in the patch just south of the wheat field.");
        q("f5", "farmer", "Sweet Tooth", "COLLECT:SUGAR_CANE:256", "coins:800;xp:FARMING:400", "f4", "Sugar cane grows along the canal.");
        q("f6", "farmer", "Melon Madness", "COLLECT:MELON:512", "coins:1200;item:HARVESTER_HELMET:1", "f5", "Melons! As many as you can carry.");
        q("f7", "farmer", "Green Thumb", "SKILL:FARMING:10", "coins:5000;item:FARMER_RING:1", "f6", "Become a real farmer. Reach Farming 10.");
        q("f8", "farmer", "Barnyard", "KILL:family:animal:30", "coins:1000;xp:FARMING:500", "f7", "The animals in the pen are getting out of hand.");
        // lumberjack
        q("l1", "lumberjack", "Timber!", "COLLECT:LOG:64", "coins:200", null, "Trees grow back here. Chop some oak.");
        q("l2", "lumberjack", "Spruce Up", "COLLECT:LOG:1:64", "coins:250;xp:FORAGING:200", "l1", "Spruce next. Every kind of tree has its own part of the forest: spruce to the north.");
        q("l3", "lumberjack", "Birch Please", "COLLECT:LOG:2:128", "coins:300;xp:FORAGING:250", "l2", "Birch now.");
        q("l4", "lumberjack", "Jungle Fever", "COLLECT:LOG:3:128", "coins:400;item:WOODCUTTERS_AXE:1", "l3", "Jungle logs, please. The jungle trees are in the south of the forest.");
        q("l5", "lumberjack", "Savanna Shift", "COLLECT:LOG_2:256", "coins:600;xp:FORAGING:600", "l4", "Acacia! The west side of the forest.");
        q("l6", "lumberjack", "Dark Forest", "COLLECT:LOG_2:1:256", "coins:800;item:SPRUCEWARDEN_CHESTPLATE:1", "l5", "Dark oak. There's a lot in the Howling Woods too.");
        q("l7", "lumberjack", "Master Logger", "SKILL:FORAGING:12", "coins:6000;item:TIMBERFALL_AXE:1", "l6", "Reach Foraging 12 and I'll give you my best axe. It fells a whole tree.");
        // miner
        q("m1", "miner", "Stone Cold", "COLLECT:COBBLESTONE:128", "coins:150", null, "Welcome to the mines. Ores grow back after a while.");
        q("m2", "miner", "Coal Rush", "COLLECT:COAL:128", "coins:250;xp:MINING:200", "m1", "Coal's the lifeblood of a miner.");
        q("m3", "miner", "Iron Will", "COLLECT:IRON_INGOT:128", "coins:400;item:IRONVEIN_HELMET:1", "m2", "There's iron here and in the Gold Mine.");
        q("m4", "miner", "Creeper Trouble", "KILL:sneaky_creeper:5", "coins:300", "m3", "Creepers keep sneaking in. Deal with them.");
        q("m5", "miner", "Deeper Down", "SKILL:MINING:5", "coins:1000;item:EXCAVATORS_PICKAXE:1", "m4", "Reach Mining 5 and the Deep Caverns are yours.");
        q("go1", "goldforger", "Gold Fever", "COLLECT:GOLD_INGOT:256", "coins:800;xp:MINING:500", "m5", "Gold, gold, gold!");
        q("go2", "goldforger", "Gilded Edge", "CRAFT:GILDED_SWORD:1", "coins:1500", "go1", "Craft a Gilded Sword. You'll need your gold collection up.");
        q("d1", "deep", "Blue Gold", "COLLECT:INK_SACK:4:512", "coins:1200;xp:MINING:800", "go1", "Lapis! It's what enchanters want.");
        q("d2", "deep", "Redstone Rush", "COLLECT:REDSTONE:512", "coins:1500;xp:MINING:1000", "d1", "Down to the Redstone Pit.");
        q("d3", "deep", "Emerald City", "COLLECT:EMERALD:128", "coins:2500;item:MERCHANT_TALISMAN:1", "d2", "Emeralds in the Emerald Cave.");
        q("d4", "deep", "Diamonds!", "COLLECT:DIAMOND:128", "coins:5000;xp:MINING:3000", "d3", "The Diamond Reserve awaits.");
        q("d5", "deep", "Obsidian Heart", "COLLECT:OBSIDIAN:128", "coins:8000;item:DEEPCORE_HELMET:1", "d4", "The very bottom: the Obsidian Sanctuary.");
        q("d6", "deep", "Deep Delver", "SKILL:MINING:20", "coins:25000;item:TITAN_PICKAXE:1", "d5", "Reach Mining 20.");
        // gravekeeper
        q("gr1", "gravekeeper", "Rest in Pieces", "KILL:zombie:25", "coins:300;xp:COMBAT:200", null, "The dead won't stay down. Thin them out.");
        q("gr2", "gravekeeper", "Villagers No More", "KILL:zombie_villager:15", "coins:400", "gr1", "The zombie villagers too.");
        q("gr3", "gravekeeper", "Dust to Dust", "COLLECT:ROTTEN_FLESH:256", "coins:600;item:ZOMBIE_RING:1", "gr2", "Bring me rotten flesh. I... have uses for it.");
        q("gr4", "gravekeeper", "The Crypt", "KILL:crypt_ghoul:20", "coins:3000;xp:COMBAT:1500", "gr3", "Ghouls in the crypt. Be careful, they hit hard.");
        q("gr5", "gravekeeper", "Lord of the Grave", "KILL:grave_lord:1", "coins:15000;item:GRAVEWALKER_KATANA:1", "gr4", "The Grave Lord rises now and then. End it.");
        // spider's den
        q("sp1", "spider", "Eight Legs", "KILL:family:arthropod:30", "coins:400;xp:COMBAT:300", null, "Spiders, spiders everywhere. I study them. Mostly from a distance.");
        q("sp2", "spider", "Silk Road", "COLLECT:STRING:256", "coins:600;item:SPIDER_RING:1", "sp1", "String for my research.");
        q("sp3", "spider", "Brood Queen", "KILL:brood_queen:1", "coins:8000;xp:COMBAT:3000", "sp2", "The Brood Queen lurks in her lair inside the hill. Find a tunnel in and bring her down.");
        // howling woods
        q("w1", "ranger", "Wolf Pack", "KILL:howling_wolf:20", "coins:800;xp:COMBAT:600", null, "The wolves here howl all night. Help me thin the pack.");
        q("w2", "ranger", "Spirits", "KILL:pack_spirit:15", "coins:1500", "w1", "Pack spirits now.");
        q("w3", "ranger", "Old Timer", "KILL:old_wolf:3", "coins:3000;item:WOLF_RING:1", "w2", "The old wolves are the worst.");
        q("w4", "ranger", "The Alpha", "KILL:alpha_wolf:1", "coins:20000;item:PET_WOLF_RARE:1", "w3", "The Alpha Wolf leads them all.");
        // blazing fortress
        q("bf1", "fortress", "Hot Stuff", "KILL:blaze:20", "coins:2000;xp:COMBAT:1500", null, "Blazes, magma cubes, wither skeletons. Welcome to the Fortress.");
        q("bf2", "fortress", "Cream of the Crop", "COLLECT:MAGMA_CREAM:256", "coins:3000", "bf1", "Magma cream, please.");
        q("bf3", "fortress", "Wither Away", "KILL:wither_skeleton:15", "coins:4000;item:EMBERPLATE_HELMET:1", "bf2", "Wither skeletons guard the corner.");
        q("bf4", "fortress", "The Warden", "KILL:magma_warden:1", "coins:40000;item:MAGMA_BUCKET:1", "bf3", "The Magma Warden. Bring friends.");
        // the end
        q("e1", "end", "Eyes on You", "KILL:enderman:30", "coins:5000;xp:COMBAT:3000", null, "Don't look them in the eye. Actually, do: they drop pearls.");
        q("e2", "end", "Acolytes", "KILL:void_acolyte:25", "coins:10000", "e1", "Void Acolytes sometimes carry Summoning Eyes.");
        q("e3", "end", "Dragon Slayer", "KILL:void_dragon:1", "coins:100000;item:DRAGONSCALE_HELMET:1", "e2", "Eight Summoning Eyes on the altar call the Void Dragon.");
        // fishing, alchemy, enchanting, pets, bank, smithing, auction, slayer, dungeon
        q("fi1", "fisherman", "Gone Fishing", "FISH:*:20", "coins:300;item:SPONGE_ROD:1", null, "Cast a line in any water: the river, the Farm lake or your island.");
        q("fi2", "fisherman", "Sea Monsters", "KILL:sea_walker:5", "coins:1500;xp:FISHING:1000", "fi1", "Sometimes you hook something bigger than a fish.");
        q("fi3", "fisherman", "Master Angler", "SKILL:FISHING:15", "coins:12000;item:ROD_OF_CHAMPIONS:1", "fi2", "Reach Fishing 15.");
        q("al1", "alchemist", "First Brew", "CRAFT:STRENGTH_POTION_1:1", "coins:400;xp:ALCHEMY:300", null, "Brewing is done in the recipe book: bottles and ingredients. Make a Strength Potion.");
        q("al2", "alchemist", "Potion Master", "SKILL:ALCHEMY:10", "coins:5000;item:GOD_POTION:1", "al1", "Reach Alchemy 10.");
        q("en1", "enchanter", "Arcane Arts", "ENCHANT:*:1", "coins:500;item:GRAND_EXPERIENCE_BOTTLE:2", null, "Enchant any item at my table. You'll need experience levels.");
        q("en2", "enchanter", "Scholar", "SKILL:ENCHANTING:10", "coins:5000;item:BOOK_SHARPNESS_5:1", "en1", "Reach Enchanting 10.");
        q("bs1", "blacksmith", "A Fresh Edge", "REFORGE:*:1", "coins:500", null, "Bring me a weapon or armour and I'll reforge it for a few coins.");
        q("bk1", "banker", "Savings", "DEPOSIT:*:10000", "coins:2000", null, "Deposit 10,000 coins and I'll add a bonus.");
        q("pt1", "pets", "Best Friend", "PET:*:1", "coins:1000;item:BEASTMASTER_TALISMAN:1", null, "Pets level up from your skill XP and give stats. Right click one, then summon it from your Pets menu.");
        q("ah1", "auction", "First Listing", "AUCTION:*:1", "coins:1000", null, "Put an item up for sale. Buy It Now or bidding, your choice.");
        q("sl1", "slayer", "Revenant Horror", "SLAYER:ZOMBIE:1", "coins:2000;item:REVENANT_FLESH:16", null, "Start a slayer quest from my menu, kill zombies until the boss appears, then defeat it.");
        q("sl2", "slayer", "Tarantula Broodfather", "SLAYER:SPIDER:1", "coins:4000;item:TARANTULA_WEB:16", "sl1", "Now the spiders.");
        q("sl3", "slayer", "Sven Packmaster", "SLAYER:WOLF:1", "coins:6000;item:WOLF_TOOTH:16", "sl2", "And the wolves.");
        q("sl4", "slayer", "Voidgloom Seraph", "SLAYER:ENDER:1", "coins:20000;item:NULL_SPHERE:16", "sl3", "The hardest of all, in The End.");
        q("dg1", "dungeon", "The First Floor", "DUNGEON:1:1", "coins:2000", null, "The Catacombs are below. Bring a party, or go alone if you're brave.");
        q("dg2", "dungeon", "Going Down", "DUNGEON:3:1", "coins:10000;item:UNDEAD_ESSENCE:50", "dg1", "Clear Floor 3.");
        q("dg3", "dungeon", "Deeper", "DUNGEON:5:1", "coins:40000;item:WITHER_ESSENCE:20", "dg2", "Clear Floor 5.");
        q("dg4", "dungeon", "The Withered King", "DUNGEON:7:1", "coins:250000;item:RECOMBOBULATOR_3000:1", "dg3", "Floor 7. The Withered King. Good luck.");
        // daily quests (three are picked each day)
        q("dz", "daily", "Daily: Graveyard Sweep", "KILL:family:undead:50", "coins:2500", null);
        q("ds", "daily", "Daily: Pest Control", "KILL:family:arthropod:40", "coins:2500", null);
        q("dw", "daily", "Daily: Wolf Watch", "KILL:howling_wolf:25", "coins:3000", null);
        q("dc", "daily", "Daily: Cobble Quota", "COLLECT:COBBLESTONE:500", "coins:2000", null);
        q("dw2", "daily", "Daily: Wheat Week", "COLLECT:WHEAT:500", "coins:2000", null);
        q("dl", "daily", "Daily: Lumber Order", "BREAK:LOG:200", "coins:2000", null);
        q("df", "daily", "Daily: Catch of the Day", "FISH:*:30", "coins:2500", null);
        q("dm", "daily", "Daily: Ore Run", "COLLECT:COAL:400", "coins:2000", null);
        q("dk", "daily", "Daily: Blaze It", "KILL:blaze:20", "coins:4000", null);
        q("de", "daily", "Daily: Enderman Hunt", "KILL:enderman:25", "coins:5000", null);
        q("dsu", "daily", "Daily: Sugar Rush", "COLLECT:SUGAR_CANE:600", "coins:2500", null);
        q("dd", "daily", "Daily: Dungeon Run", "DUNGEON:*:1", "coins:6000", null);
    }

    static Q daily(String id) { for (Q q : DAILY) if (q.id.equals(id)) return q; return null; }

    public static void rollDailies(Profile pr) {
        int day = (int) LocalDate.now().toEpochDay();
        if (pr.dailyDay == day) return;
        pr.dailyDay = day;
        for (String d : pr.dailies) pr.questProgress.remove("daily:" + d);
        List<Q> pool = new ArrayList<>(DAILY);
        Collections.shuffle(pool, new Random(day * 31L + (pr.uuid == null ? 0 : pr.uuid.hashCode())));
        pr.dailies.clear();
        for (int i = 0; i < 3; i++) pr.dailies.add(pool.get(i).id);
    }

    static boolean matches(Q q, String type, String target) {
        if (!q.type.equals(type)) return false;
        if (q.target.equals("*")) return true;
        if (q.target.equals(target)) return true;
        if (q.target.startsWith("family:")) { Mobs.Def d = Mobs.DEFS.get(target); return d != null && q.target.substring(7).equals(d.family); }
        return false;
    }

    /** Something happened that quests might count. For SKILL, amount is the new level. */
    public static void event(Player p, String type, String target, int amount) {
        Profile pr = Data.get(p);
        for (String id : new ArrayList<>(pr.questsActive)) {
            Q q = ALL.get(id);
            if (q == null) { pr.questsActive.remove(id); continue; }
            if (!matches(q, type, target)) continue;
            int prog = type.equals("SKILL") ? amount : pr.questProgress.getOrDefault(id, 0) + amount;
            pr.questProgress.put(id, prog);
            if (prog >= q.amount) complete(p, pr, q, false);
        }
        for (String id : pr.dailies) {
            Q q = daily(id);
            Integer cur = pr.questProgress.get("daily:" + id);
            if (q == null || cur != null && cur < 0 || !matches(q, type, target)) continue;
            int prog = (cur == null ? 0 : cur) + amount;
            pr.questProgress.put("daily:" + id, prog);
            if (prog >= q.amount) { pr.questProgress.put("daily:" + id, -1); complete(p, pr, q, true); }
        }
    }

    static void complete(Player p, Profile pr, Q q, boolean daily) {
        if (!daily) { pr.questsActive.remove(q.id); pr.questsDone.add(q.id); pr.questProgress.remove(q.id); }
        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "  QUEST COMPLETE " + ChatColor.YELLOW + q.title);
        for (String r : q.reward.split(";")) {
            String[] x = r.split(":");
            switch (x[0]) {
                case "coins": pr.purse += Double.parseDouble(x[1]); p.sendMessage(ChatColor.GRAY + "   +" + ChatColor.GOLD + U.n(Double.parseDouble(x[1])) + " Coins"); break;
                case "item": {
                    String id = r.substring(5, r.lastIndexOf(':'));
                    int n = Integer.parseInt(x[x.length - 1]);
                    Gui.give(p, Items.make(id, n));
                    ItemDef d = Items.get(id);
                    p.sendMessage(ChatColor.GRAY + "   +" + (d == null ? id : d.rarity.color + d.name) + (n > 1 ? ChatColor.GRAY + " x" + n : ""));
                    break;
                }
                case "xp": Skills.add(p, x[1], Double.parseDouble(x[2])); p.sendMessage(ChatColor.GRAY + "   +" + ChatColor.DARK_AQUA + x[2] + " " + U.title(x[1]) + " XP"); break;
            }
        }
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        if (!daily) {
            for (Q n : ALL.values()) if (q.id.equals(n.pre) && !pr.questsDone.contains(n.id)) {
                Npcs.Npc giver = Npcs.ALL.get(n.giver);
                p.sendMessage(ChatColor.YELLOW + "   Next: talk to " + (giver == null ? n.giver : giver.name) + ChatColor.YELLOW + ".");
                break;
            }
        }
    }

    /** An NPC who gives quests was clicked. Returns true if the click was used up by quest talk. */
    public static boolean talk(Player p, String giver, Npcs.Npc npc) {
        Profile pr = Data.get(p);
        boolean hasService = npc.roles.replace("quest:" + giver, "").replace(",", "").trim().length() > 0;
        for (Q q : ALL.values()) {
            if (!q.giver.equals(giver) || pr.questsDone.contains(q.id)) continue;
            if (pr.questsActive.contains(q.id)) {
                int prog = pr.questProgress.getOrDefault(q.id, 0);
                Npcs.say(p, npc.id, "How's it going? " + ChatColor.YELLOW + q.objective() + ChatColor.GRAY + " (" + Math.min(prog, q.amount) + "/" + q.amount + ")");
                if (q.type.equals("SKILL") && pr.skill(q.target) >= q.amount) complete(p, pr, q, false);
                return !hasService;
            }
            if (q.pre != null && !pr.questsDone.contains(q.pre)) {
                Q pre = ALL.get(q.pre);
                if (pre != null && !pre.giver.equals(giver)) { Npcs.say(p, npc.id, "Come back once you've finished " + ChatColor.YELLOW + pre.title + ChatColor.WHITE + "."); return !hasService; }
                return false;
            }
            for (String line : q.say) Npcs.say(p, npc.id, line);
            pr.questsActive.add(q.id);
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "  NEW QUEST " + ChatColor.YELLOW + q.title + ChatColor.GRAY + " - " + q.objective());
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_PLING, 0.8f, 1.4f);
            if (q.type.equals("SKILL") && pr.skill(q.target) >= q.amount) complete(p, pr, q, false);
            return true;
        }
        return false;
    }

    /** The objective line for the sidebar. */
    public static String current(Profile pr) {
        for (String id : pr.questsActive) {
            Q q = ALL.get(id);
            if (q != null) return q.objective() + (q.amount > 1 && !q.type.equals("SKILL") ? " (" + Math.min(q.amount, pr.questProgress.getOrDefault(id, 0)) + "/" + q.amount + ")" : "");
        }
        if (!pr.questsDone.contains("g1")) return "Talk to Pip the Guide";
        return null;
    }
}
