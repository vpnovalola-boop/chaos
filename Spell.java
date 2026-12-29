package com.chaosweaver;

/** Порядок важен: по номеру передаются пакеты и называются значки. */
public enum Spell {
    BOLT(6, 10),
    BARRAGE(20, 100),
    BEAM(30, 160),
    WAVE(25, 120),
    METEOR(40, 300),
    GRIP(10, 20),
    STASIS(20, 200),
    MIND(30, 300),
    NIGHTMARE(25, 240),
    SHIELD(20, 200),
    DOME(35, 500),
    BLINK(12, 40),
    FLIGHT(10, 20),
    VEIL(20, 400),
    MEND(35, 400),
    SIGHT(10, 200);

    public final int mana;
    public final int cooldown;

    Spell(int mana, int cooldown) {
        this.mana = mana;
        this.cooldown = cooldown;
    }

    public String key() {
        return "spell.chaosweaver." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
