package panes.sb;

/** A right-click item ability: kind (what it does) x element (how it looks and its side effect). */
public final class Ability {
    public enum Kind {
        BOLT("Bolt", "Fire a bolt that explodes on impact, dealing %s damage to enemies nearby."),
        NOVA("Nova", "Release a burst around you, dealing %s damage to enemies within 6 blocks."),
        DASH("Dash", "Dash 8 blocks forward, dealing %s damage to enemies you pass."),
        BEAM("Beam", "Fire a beam 20 blocks long, dealing %s damage to every enemy it hits."),
        SLAM("Slam", "Slam the ground, dealing %s damage and launching nearby enemies."),
        VOLLEY("Volley", "Shoot 5 arrows at once."),
        MEND("Mend", "Heal yourself and players near you for %s health."),
        SURGE("Surge", "Gain %s Strength and +40 Speed for 10 seconds."),
        DRAIN("Drain", "Deal %s damage to the nearest enemy and heal for 25% of it."),
        STORM("Storm", "Call down 6 strikes around you, each dealing %s damage."),
        WARP("Warp", "Teleport 8 blocks ahead and gain +50 Speed for 3 seconds.");
        public final String word, text;
        Kind(String w, String t) { word = w; text = t; }
    }

    public enum Element {
        FIRE("Ember", "sets enemies on fire"), FROST("Frost", "slows enemies"), STORM("Thunder", "strikes with lightning"),
        VOID("Void", "pulls enemies in"), VENOM("Venom", "poisons enemies"), HOLY("Radiant", "heals you a little"),
        SHADOW("Shadow", "blinds enemies"), NATURE("Verdant", "regenerates you"), EARTH("Stone", "knocks enemies up"),
        ARCANE("Arcane", "deals 20% more damage"), WATER("Tidal", "knocks enemies back"), BLOOD("Crimson", "steals life");
        public final String word, effect;
        Element(String w, String e) { word = w; effect = e; }
    }

    public final String name;
    public final Kind kind;
    public final Element el;
    public final double power;    // base damage (or heal / strength)
    public final int mana, cd;    // mana cost, cooldown in ticks

    public Ability(String name, Kind kind, Element el, double power, int mana, int cd) {
        this.name = name; this.kind = kind; this.el = el; this.power = power; this.mana = mana; this.cd = cd;
    }
}
