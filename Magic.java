package com.chaosweaver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

@EventBusSubscriber(modid = ChaosWeaver.ID)
public final class Magic {
    private static final String COLOR = "cw_color";
    private static final String FLYING = "cw_flight";

    /** Временное состояние одного игрока. */
    private static final class Data {
        float mana = 100;
        final int[] cooldown = new int[Spell.values().length];
        int shield, dome, mind, stasis, grip, barrage, meteor;
        UUID gripped, controlled, frozen;
        Vec3 meteorAt;
        final List<Bolt> bolts = new ArrayList<>();
    }

    private static final class Bolt {
        Vec3 pos;
        final Vec3 velocity;
        int life = 30;
        Bolt(Vec3 pos, Vec3 velocity) { this.pos = pos; this.velocity = velocity; }
    }

    private static final Map<UUID, Data> DATA = new HashMap<>();

    private static Data data(Player p) {
        return DATA.computeIfAbsent(p.getUUID(), k -> new Data());
    }

    private static boolean crowned(Player p) {
        return p.getItemBySlot(EquipmentSlot.HEAD).is(ChaosWeaver.DIADEM.get());
    }

    private static int color(Player p) {
        return p.getPersistentData().contains(COLOR) ? p.getPersistentData().getInt(COLOR) : 0xE0102A;
    }

    static void setColor(ServerPlayer p, int rgb) {
        p.getPersistentData().putInt(COLOR, rgb & 0xFFFFFF);
    }

    // ---------- визуальные эффекты ----------

    private static Vector3f vec(int rgb, float mul) {
        return new Vector3f(((rgb >> 16) & 255) / 255F * mul, ((rgb >> 8) & 255) / 255F * mul, (rgb & 255) / 255F * mul);
    }

    private static ParticleOptions glow(Player p, float size) {
        return new DustColorTransitionOptions(vec(color(p), 1F), vec(color(p), 0.25F), size);
    }

    private static ParticleOptions core(Player p, float size) {
        Vector3f c = vec(color(p), 1F).lerp(new Vector3f(1, 1, 1), 0.55F);
        return new DustParticleOptions(c, size);
    }

    private static void dot(ServerLevel level, ParticleOptions o, Vec3 at, int count, double spread) {
        level.sendParticles(o, at.x, at.y, at.z, count, spread, spread, spread, 0.01);
    }

    /** Луч из двух переплетённых спиралей вокруг яркой сердцевины. */
    private static void tendril(ServerPlayer p, Vec3 from, Vec3 to, double radius) {
        ServerLevel level = p.serverLevel();
        Vec3 line = to.subtract(from);
        double length = line.length();
        if (length < 0.1) return;
        Vec3 dir = line.normalize();
        Vec3 side = dir.cross(Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = dir.cross(side).normalize();
        double phase = level.getGameTime() * 0.6;
        for (double d = 0; d < length; d += 0.25) {
            Vec3 point = from.add(dir.scale(d));
            double a = d * 3 + phase;
            Vec3 offset = side.scale(Math.cos(a) * radius).add(up.scale(Math.sin(a) * radius));
            dot(level, glow(p, 0.9F), point.add(offset), 1, 0);
            dot(level, glow(p, 0.9F), point.subtract(offset), 1, 0);
            dot(level, core(p, 0.6F), point, 1, 0.02);
        }
    }

    private static void ring(ServerPlayer p, Vec3 center, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            dot(p.serverLevel(), glow(p, 1.3F), center.add(Math.cos(a) * radius, 0, Math.sin(a) * radius), 1, 0.05);
        }
    }

    private static void sphere(ServerPlayer p, Vec3 center, double radius, int points) {
        double turn = p.serverLevel().getGameTime() * 0.15;
        for (int i = 0; i < points; i++) {
            double y = 1 - 2 * (i + 0.5) / points;
            double r = Math.sqrt(1 - y * y);
            double a = i * 2.39996 + turn;
            dot(p.serverLevel(), glow(p, 0.8F), center.add(Math.cos(a) * r * radius, y * radius, Math.sin(a) * r * radius), 1, 0);
        }
    }

    private static Vec3 hand(Player p) {
        Vec3 look = p.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
        return p.getEyePosition().add(look.scale(0.7)).add(right.scale(0.35)).add(0, -0.3, 0);
    }

    private static void play(ServerPlayer p, net.minecraft.sounds.SoundEvent s, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 1.0F, pitch);
    }

    // ---------- цели ----------

    private static Vec3 aim(Player p, double range) {
        HitResult hit = p.pick(range, 0, false);
        return hit.getLocation();
    }

    private static LivingEntity looked(Player p, double range) {
        Vec3 from = p.getEyePosition();
        Vec3 to = aim(p, range);
        AABB box = new AABB(from, to).inflate(1.5);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, from, to, box,
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator(), from.distanceToSqr(to) + 1);
        return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
    }

    private static boolean controllable(LivingEntity e) {
        return e instanceof Mob && !(e instanceof EnderDragon) && !(e instanceof WitherBoss);
    }

    private static List<LivingEntity> around(ServerPlayer p, Vec3 center, double radius) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e != p && e.isAlive() && e.position().distanceTo(center) <= radius);
    }

    private static void harm(ServerPlayer p, LivingEntity target, float amount) {
        target.hurt(p.damageSources().indirectMagic(p, p), amount);
    }

    private static void push(LivingEntity target, Vec3 velocity) {
        target.setDeltaMovement(velocity);
        target.hurtMarked = true;
    }

    private static void effect(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> type, int ticks, int level) {
        e.addEffect(new MobEffectInstance(type, ticks, level));
    }

    private static Entity find(ServerPlayer p, UUID id) {
        return id == null ? null : p.serverLevel().getEntity(id);
    }

    // ---------- заклинания ----------

    static void cast(ServerPlayer p, int index) {
        if (index < 0 || index >= Spell.values().length || !crowned(p) || !p.isAlive() || p.isSpectator()) return;
        Spell spell = Spell.values()[index];
        Data d = data(p);

        // Повторное нажатие во время захвата - бросок, без затрат.
        if (spell == Spell.GRIP && d.grip > 0) {
            if (find(p, d.gripped) instanceof LivingEntity target) {
                push(target, p.getLookAngle().scale(2.6));
                harm(p, target, 6);
                tendril(p, hand(p), target.getBoundingBox().getCenter(), 0.4);
                play(p, ChaosWeaver.S_WAVE.get(), 1.4F);
            }
            d.grip = 0;
            return;
        }
        if (d.cooldown[index] > 0) return;
        if (!p.isCreative() && d.mana < spell.mana) {
            p.displayClientMessage(Component.translatable("msg.chaosweaver.no_mana"), true);
            return;
        }
        if (!perform(p, d, spell)) {
            p.displayClientMessage(Component.translatable("msg.chaosweaver.no_target"), true);
            return;
        }
        if (!p.isCreative()) d.mana -= spell.mana;
        d.cooldown[index] = spell.cooldown;
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        dot(p.serverLevel(), glow(p, 1.2F), hand(p), 14, 0.15);
    }

    private static boolean perform(ServerPlayer p, Data d, Spell spell) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        switch (spell) {
            case BOLT -> {
                d.bolts.add(new Bolt(hand(p), p.getLookAngle().scale(1.6)));
                play(p, ChaosWeaver.S_BOLT.get(), 1F);
            }
            case BARRAGE -> {
                d.barrage = 24;
                play(p, ChaosWeaver.S_BOLT.get(), 0.8F);
            }
            case BEAM -> {
                Vec3 end = aim(p, 32);
                tendril(p, hand(p), end, 0.35);
                AABB box = new AABB(eye, end).inflate(1.5);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != p && e.isAlive())) {
                    if (e.getBoundingBox().inflate(0.5).clip(eye, end).isPresent()) harm(p, e, 16);
                }
                dot(level, core(p, 2F), end, 40, 0.5);
                play(p, ChaosWeaver.S_BOLT.get(), 0.5F);
            }
            case WAVE -> {
                for (int r = 2; r <= 8; r += 2) ring(p, p.position().add(0, 0.3, 0), r, r * 16);
                for (LivingEntity e : around(p, p.position(), 8)) {
                    Vec3 away = e.position().subtract(p.position()).normalize();
                    harm(p, e, 8);
                    push(e, away.scale(1.6).add(0, 0.6, 0));
                }
                play(p, ChaosWeaver.S_WAVE.get(), 1F);
            }
            case METEOR -> {
                d.meteorAt = aim(p, 48);
                d.meteor = 40;
                play(p, ChaosWeaver.S_WAVE.get(), 0.6F);
            }
            case GRIP -> {
                LivingEntity t = looked(p, 24);
                if (t == null || !controllable(t)) return false;
                d.gripped = t.getUUID();
                d.grip = 120;
                play(p, ChaosWeaver.S_GRIP.get(), 1F);
            }
            case STASIS -> {
                LivingEntity t = looked(p, 24);
                if (t == null || !controllable(t)) return false;
                d.frozen = t.getUUID();
                d.stasis = 100;
                effect(t, MobEffects.MOVEMENT_SLOWDOWN, 100, 10);
                effect(t, MobEffects.WEAKNESS, 100, 4);
                play(p, ChaosWeaver.S_GRIP.get(), 0.7F);
            }
            case MIND -> {
                LivingEntity t = looked(p, 24);
                if (t == null || !controllable(t)) return false;
                d.controlled = t.getUUID();
                d.mind = 400;
                effect(t, MobEffects.DAMAGE_BOOST, 400, 1);
                effect(t, MobEffects.DAMAGE_RESISTANCE, 400, 1);
                tendril(p, hand(p), t.getEyePosition(), 0.25);
                play(p, ChaosWeaver.S_MIND.get(), 1F);
            }
            case NIGHTMARE -> {
                List<LivingEntity> targets = around(p, p.position(), 10);
                if (targets.isEmpty()) return false;
                for (LivingEntity e : targets) {
                    effect(e, MobEffects.DARKNESS, 160, 0);
                    effect(e, MobEffects.CONFUSION, 160, 0);
                    effect(e, MobEffects.MOVEMENT_SLOWDOWN, 160, 3);
                    effect(e, MobEffects.WEAKNESS, 160, 2);
                    tendril(p, hand(p), e.getEyePosition(), 0.15);
                }
                play(p, ChaosWeaver.S_MIND.get(), 0.65F);
            }
            case SHIELD -> {
                d.shield = 120;
                play(p, ChaosWeaver.S_SHIELD.get(), 1F);
            }
            case DOME -> {
                d.dome = 200;
                play(p, ChaosWeaver.S_SHIELD.get(), 0.6F);
            }
            case BLINK -> {
                HitResult hit = p.pick(32, 0, false);
                Vec3 to = hit.getLocation().subtract(p.getLookAngle().scale(0.8));
                Vec3 delta = to.subtract(p.position());
                if (!level.noCollision(p, p.getBoundingBox().move(delta))) {
                    to = to.add(0, 1, 0);
                    delta = to.subtract(p.position());
                    if (!level.noCollision(p, p.getBoundingBox().move(delta))) return false;
                }
                dot(level, glow(p, 1.8F), p.position().add(0, 1, 0), 60, 0.4);
                p.teleportTo(to.x, to.y, to.z);
                p.fallDistance = 0;
                dot(level, glow(p, 1.8F), to.add(0, 1, 0), 60, 0.4);
                play(p, ChaosWeaver.S_BLINK.get(), 1F);
            }
            case FLIGHT -> {
                if (p.getPersistentData().getBoolean(FLYING)) stopFlight(p);
                else {
                    p.getPersistentData().putBoolean(FLYING, true);
                    p.getAbilities().mayfly = true;
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                }
                play(p, ChaosWeaver.S_GRIP.get(), 1.3F);
            }
            case VEIL -> {
                effect(p, MobEffects.INVISIBILITY, 200, 0);
                effect(p, MobEffects.MOVEMENT_SPEED, 200, 1);
                for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) {
                    m.setTarget(null);
                }
                dot(level, glow(p, 2F), p.position().add(0, 1, 0), 80, 0.6);
                play(p, ChaosWeaver.S_BLINK.get(), 0.7F);
            }
            case MEND -> {
                p.heal(10);
                effect(p, MobEffects.REGENERATION, 160, 1);
                p.removeEffect(MobEffects.POISON);
                p.removeEffect(MobEffects.WITHER);
                p.clearFire();
                sphere(p, p.position().add(0, 1, 0), 1.0, 80);
                play(p, ChaosWeaver.S_SHIELD.get(), 1.5F);
            }
            case SIGHT -> {
                for (LivingEntity e : around(p, p.position(), 40)) effect(e, MobEffects.GLOWING, 200, 0);
                effect(p, MobEffects.NIGHT_VISION, 600, 0);
                ring(p, p.position().add(0, 1, 0), 3, 48);
                play(p, ChaosWeaver.S_MIND.get(), 1.4F);
            }
        }
        return true;
    }

    // ---------- каждый тик ----------

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Data d = data(p);
        if (!crowned(p) || !p.isAlive()) {
            d.shield = d.dome = d.mind = d.stasis = d.grip = d.barrage = d.meteor = 0;
            d.bolts.clear();
            if (p.getPersistentData().getBoolean(FLYING)) stopFlight(p);
            return;
        }
        ServerLevel level = p.serverLevel();
        long time = level.getGameTime();
        d.mana = Math.min(100, d.mana + 0.35F);
        for (int i = 0; i < d.cooldown.length; i++) if (d.cooldown[i] > 0) d.cooldown[i]--;

        tickBolts(p, d);

        if (d.barrage > 0 && d.barrage-- % 4 == 0) {
            Vec3 spread = new Vec3(p.getRandom().nextGaussian(), p.getRandom().nextGaussian(), p.getRandom().nextGaussian()).scale(0.05);
            d.bolts.add(new Bolt(hand(p), p.getLookAngle().add(spread).normalize().scale(1.6)));
            play(p, ChaosWeaver.S_BOLT.get(), 1.3F);
        }

        if (d.meteor > 0) {
            d.meteor--;
            ring(p, d.meteorAt.add(0, 0.2, 0), 4, 32);
            double height = d.meteor * 0.6;
            dot(level, core(p, 3F), d.meteorAt.add(0, height, 0), 30, 0.5);
            dot(level, glow(p, 2F), d.meteorAt.add(0, height + 1.5, 0), 20, 0.7);
            if (d.meteor == 0) {
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, d.meteorAt.x, d.meteorAt.y, d.meteorAt.z, 1, 0, 0, 0, 0);
                dot(level, glow(p, 3F), d.meteorAt, 150, 2);
                for (LivingEntity e : around(p, d.meteorAt, 5)) harm(p, e, 22);
                level.playSound(null, d.meteorAt.x, d.meteorAt.y, d.meteorAt.z, ChaosWeaver.S_WAVE.get(), SoundSource.PLAYERS, 2F, 0.7F);
            }
        }

        if (d.grip > 0) {
            d.grip--;
            if (find(p, d.gripped) instanceof LivingEntity t && t.isAlive()) {
                Vec3 want = p.getEyePosition().add(p.getLookAngle().scale(6));
                push(t, want.subtract(t.getBoundingBox().getCenter()).scale(0.35));
                t.fallDistance = 0;
                if (time % 2 == 0) {
                    tendril(p, hand(p), t.getBoundingBox().getCenter(), 0.2);
                    sphere(p, t.getBoundingBox().getCenter(), t.getBbHeight() * 0.7, 24);
                }
            } else d.grip = 0;
        }

        if (d.stasis > 0) {
            d.stasis--;
            if (find(p, d.frozen) instanceof LivingEntity t && t.isAlive()) {
                push(t, Vec3.ZERO);
                if (time % 4 == 0) {
                    for (int i = 0; i < 3; i++) ring(p, t.position().add(0, t.getBbHeight() * (i + 0.5) / 3, 0), t.getBbWidth(), 16);
                }
            } else d.stasis = 0;
        }

        if (d.mind > 0) {
            d.mind--;
            if (find(p, d.controlled) instanceof Mob m && m.isAlive()) {
                LivingEntity target = m.getTarget();
                if (target == null || target == p || !target.isAlive()) {
                    LivingEntity next = null;
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(16),
                            e -> e != m && e != p && e instanceof Mob && e.isAlive())) {
                        if (next == null || m.distanceToSqr(e) < m.distanceToSqr(next)) next = e;
                    }
                    m.setTarget(next);
                }
                if (time % 5 == 0) ring(p, m.position().add(0, m.getBbHeight() + 0.3, 0), 0.35, 10);
                if (d.mind == 0) m.setTarget(null);
            } else d.mind = 0;
        }

        if (d.shield > 0) {
            d.shield--;
            if (time % 2 == 0) sphere(p, p.position().add(0, 1, 0), 1.4, 60);
            reflect(p, 2.5);
        }

        if (d.dome > 0) {
            d.dome--;
            Vec3 c = p.position().add(0, 1, 0);
            if (time % 3 == 0) sphere(p, c, 5, 220);
            reflect(p, 5);
            for (LivingEntity e : around(p, c, 5.5)) {
                if (e instanceof net.minecraft.world.entity.monster.Enemy) {
                    push(e, e.position().subtract(p.position()).normalize().scale(0.8).add(0, 0.2, 0));
                }
            }
        }

        if (p.getPersistentData().getBoolean(FLYING)) {
            if (!p.getAbilities().mayfly) {
                p.getAbilities().mayfly = true;
                p.onUpdateAbilities();
            }
            p.fallDistance = 0;
            if (p.getAbilities().flying) {
                dot(level, glow(p, 1.4F), p.position(), 4, 0.25);
                if (!p.isCreative()) {
                    d.mana = Math.max(0, d.mana - 0.55F);
                    if (d.mana <= 0) {
                        stopFlight(p);
                        effect(p, MobEffects.SLOW_FALLING, 200, 0);
                    }
                }
            }
        }

        if (time % 4 == 0) {
            int ready = 0;
            for (int i = 0; i < d.cooldown.length; i++) if (d.cooldown[i] == 0) ready |= 1 << i;
            PacketDistributor.sendToPlayer(p, new Net.State((int) d.mana, color(p), ready));
        }
    }

    private static void tickBolts(ServerPlayer p, Data d) {
        ServerLevel level = p.serverLevel();
        d.bolts.removeIf(b -> {
            Vec3 next = b.pos.add(b.velocity);
            tendril(p, b.pos, next, 0.15);
            dot(level, core(p, 1.8F), next, 6, 0.08);
            boolean blocked = level.clip(new net.minecraft.world.level.ClipContext(b.pos, next,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS;
            boolean hit = false;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(b.pos, next).inflate(1),
                    e -> e != p && e.isAlive())) {
                if (e.getBoundingBox().inflate(0.3).clip(b.pos, next).isPresent()) {
                    harm(p, e, 7);
                    hit = true;
                    break;
                }
            }
            b.pos = next;
            if (hit || blocked) dot(level, glow(p, 1.5F), next, 30, 0.4);
            return hit || blocked || --b.life <= 0;
        });
    }

    private static void reflect(ServerPlayer p, double radius) {
        for (Projectile shot : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(radius),
                s -> s.getOwner() != p)) {
            Vec3 toPlayer = p.getEyePosition().subtract(shot.position());
            if (shot.getDeltaMovement().dot(toPlayer) > 0) {
                shot.setDeltaMovement(shot.getDeltaMovement().scale(-0.8));
                shot.hurtMarked = true;
                dot(p.serverLevel(), core(p, 1.5F), shot.position(), 12, 0.2);
            }
        }
    }

    private static void stopFlight(ServerPlayer p) {
        p.getPersistentData().remove(FLYING);
        if (!p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Data d = data(p);
        // /kill и бездна пробивают щит.
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (d.shield > 0) {
            event.setCanceled(true);
            dot(p.serverLevel(), core(p, 2F), p.position().add(0, 1, 0), 30, 0.7);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        DATA.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().contains(COLOR)) {
            event.getEntity().getPersistentData().putInt(COLOR, color(event.getOriginal()));
        }
    }
}
