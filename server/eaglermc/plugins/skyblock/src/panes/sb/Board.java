package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;

/** Flicker-free sidebar (16 + 16 characters per line on 1.12). */
public final class Board {
    private final Scoreboard sb;
    private final Objective obj;
    private int shown;

    public Board(Player p, String title) {
        sb = Bukkit.getScoreboardManager().getNewScoreboard();
        obj = sb.registerNewObjective("sb", "dummy");
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.setDisplayName(title);
        p.setScoreboard(sb);
    }

    /** Hide the name tags of the fake-player NPCs (their names show as holograms instead). */
    public void hideNames(java.util.Collection<String> names) {
        Team t = sb.getTeam("npcs");
        if (t == null) { t = sb.registerNewTeam("npcs"); t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER); }
        for (String n : names) if (!t.hasEntry(n)) t.addEntry(n);
    }

    private static String key(int i) { return ChatColor.values()[i].toString() + ChatColor.RESET; }

    public void lines(List<String> lines) {
        int n = Math.min(15, lines.size());
        for (int i = 0; i < n; i++) {
            String line = lines.get(i), pre, suf = "";
            if (line.length() <= 16) pre = line;
            else {
                int cut = 16;
                if (line.charAt(cut - 1) == ChatColor.COLOR_CHAR) cut--;
                pre = line.substring(0, cut);
                suf = ChatColor.getLastColors(pre) + line.substring(cut);
                if (suf.length() > 16) suf = suf.substring(0, 16);
            }
            Team t = sb.getTeam("l" + i);
            if (t == null) { t = sb.registerNewTeam("l" + i); t.addEntry(key(i)); }
            if (!pre.equals(t.getPrefix())) t.setPrefix(pre);
            if (!suf.equals(t.getSuffix())) t.setSuffix(suf);
            if (i >= shown || obj.getScore(key(i)).getScore() != n - i) obj.getScore(key(i)).setScore(n - i);
        }
        for (int i = n; i < shown; i++) sb.resetScores(key(i));
        shown = n;
    }
}
