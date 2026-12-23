package emaki.jiuwu.craft.corelib.api.action.builtin.stage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.ValueParsers;
import emaki.jiuwu.craft.corelib.api.action.builtin.BaseStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.StageSupport;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionDomain;
import emaki.jiuwu.craft.corelib.api.action.CoreActionKeys;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreCancellationToken;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameter;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameterType;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.Texts;

public final class ProjectileStage extends BaseStage {

    private final EmakiScheduling scheduling;
    private final Plugin owner;

    public ProjectileStage(EmakiScheduling scheduling, Plugin owner) {
        super("projectile", "combat", "从施法者处发射一枚自动飞行的弹射物.",
                CoreTargetRequirement.OPTIONAL, CoreActionExecutionDomain.CONTEXT_ENTITY,
                CoreStageParameter.optional("speed", CoreStageParameterType.DOUBLE, "1.5",
                        "每 tick 移动的方块数"),
                CoreStageParameter.optional("gravity", CoreStageParameterType.DOUBLE, "0.05",
                        "每 tick 的下拉力"),
                CoreStageParameter.optional("lifetime", CoreStageParameterType.INTEGER, "60",
                        "最大存活 tick 数"),
                CoreStageParameter.optional("hit_radius", CoreStageParameterType.DOUBLE, "0.5",
                        "命中检测半径"),
                CoreStageParameter.optional("pierce", CoreStageParameterType.INTEGER, "0",
                        "弹射物可额外穿透的实体数量"),
                CoreStageParameter.optional("homing", CoreStageParameterType.BOOLEAN, "false",
                        "朝当前目标转向"),
                CoreStageParameter.optional("homing_strength", CoreStageParameterType.DOUBLE, "0.1",
                        "追踪转向强度"),
                CoreStageParameter.optional("particle", CoreStageParameterType.STRING, "flame",
                        "拖尾粒子键"),
                CoreStageParameter.optional("damage", CoreStageParameterType.DOUBLE, "0",
                        "命中造成的伤害, 0 表示无伤害"),
                CoreStageParameter.optional("direction", CoreStageParameterType.STRING, "look",
                        "初始方向: look 或 target"));
        this.scheduling = scheduling;
        this.owner = owner;
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        LivingEntity caster = StageSupport.livingEntity(context.caster());
        if (caster == null) {
            return CoreActionOutcome.skipped("action.stage.projectile.no_caster_entity");
        }
        Location start = caster.getEyeLocation();
        World world = start.getWorld();
        if (world == null) {
            return CoreActionOutcome.skipped("action.stage.projectile.no_world");
        }
        if (scheduling == null || owner == null) {
            return CoreActionOutcome.skipped("action.stage.projectile.no_scheduler");
        }

        Settings settings = Settings.of(arguments);
        Location aim = aimLocation(context, settings.direction(), start);
        Vector velocity = initialVelocity(start, aim, settings.speed());
        CoreCancellationToken cancellation = context.get(CoreActionKeys.CANCELLATION).orElse(null);
        new Flight(settings, caster, start.clone(), velocity, aim, cancellation).scheduleNextTick();
        return CoreActionOutcome.success(Map.of("launched", true));
    }

    private Location aimLocation(CoreStageContext context, String direction, Location start) {
        if (!"target".equals(direction)) {
            return null;
        }
        Location target = context.currentTarget().location();
        if (target == null || target.getWorld() != start.getWorld()) {
            return null;
        }
        return target.clone().add(0D, 1D, 0D);
    }

    private Vector initialVelocity(Location start, Location aim, double speed) {
        Vector direction = aim == null
                ? start.getDirection()
                : aim.toVector().subtract(start.toVector());
        if (direction.lengthSquared() <= 0D) {
            direction = start.getDirection();
        }
        return direction.normalize().multiply(speed);
    }

    private record Settings(double speed,
            double gravity,
            int lifetime,
            double hitRadius,
            int pierce,
            boolean homing,
            double homingStrength,
            Particle particle,
            double damage,
            String direction) {

        static Settings of(CoreResolvedArguments arguments) {
            String particleKey = Texts.trim(arguments.getString("particle", "flame"));
            Particle particle = ValueParsers.parseParticle(particleKey);
            return new Settings(arguments.getDouble("speed", 1.5D),
                    arguments.getDouble("gravity", 0.05D),
                    Math.max(0, arguments.getInt("lifetime", 60)),
                    Math.max(0D, arguments.getDouble("hit_radius", 0.5D)),
                    Math.max(0, arguments.getInt("pierce", 0)),
                    arguments.getBoolean("homing", false),
                    arguments.getDouble("homing_strength", 0.1D),
                    particle,
                    arguments.getDouble("damage", 0D),
                    Texts.trim(arguments.getString("direction", "look")).toLowerCase(Locale.ROOT));
        }
    }

    private final class Flight {

        private final Settings settings;
        private final LivingEntity caster;
        private final Location current;
        private final Vector velocity;
        private final Location aim;
        private final CoreCancellationToken cancellation;
        private final List<Entity> alreadyHit = new ArrayList<>();
        private int ticksLived;
        private int pierceRemaining;

        private Flight(Settings settings,
                LivingEntity caster,
                Location current,
                Vector velocity,
                Location aim,
                CoreCancellationToken cancellation) {
            this.settings = settings;
            this.caster = caster;
            this.current = current;
            this.velocity = velocity;
            this.aim = aim;
            this.cancellation = cancellation;
            this.pierceRemaining = settings.pierce();
        }

        private void scheduleNextTick() {
            if (cancelled() || ticksLived >= settings.lifetime()) {
                return;
            }
            ticksLived++;
            velocity.setY(velocity.getY() - settings.gravity());
            applyHoming();
            current.add(velocity);
            if (current.getWorld() == null) {
                return;
            }
            TaskToken token = scheduling.runAtLocationLater(owner, current.clone(), this::tick, 1L);
            if (token == null || token == TaskToken.UNAVAILABLE) {
                return;
            }
        }

        private void applyHoming() {
            if (!settings.homing() || aim == null || aim.getWorld() != current.getWorld()) {
                return;
            }
            Vector toTarget = aim.toVector().subtract(current.toVector());
            if (toTarget.lengthSquared() <= 0.0001D) {
                return;
            }
            velocity.add(toTarget.normalize().multiply(settings.homingStrength()));
            if (velocity.lengthSquared() > 0D) {
                velocity.normalize().multiply(settings.speed());
            }
        }

        private void tick() {
            if (cancelled()) {
                return;
            }
            World world = current.getWorld();
            if (world == null || current.getBlock().getType().isSolid()) {
                return;
            }
            if (settings.particle() != null) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "execute in " + world.getKey() + " run particle " + settings.particle().getKey()
                                + " " + current.getX() + " " + current.getY() + " " + current.getZ()
                                + " 0 0 0 0 1 force");
            }
            if (applyHits(world)) {
                return;
            }
            scheduleNextTick();
        }

        private boolean applyHits(World world) {
            Collection<Entity> nearby = world.getNearbyEntities(current,
                    settings.hitRadius(), settings.hitRadius(), settings.hitRadius());
            for (Entity entity : nearby) {
                if (!(entity instanceof LivingEntity living)
                        || entity.equals(caster)
                        || alreadyHit.contains(entity)) {
                    continue;
                }
                alreadyHit.add(entity);
                if (settings.damage() > 0D) {
                    living.damage(settings.damage(), caster);
                }
                if (pierceRemaining <= 0) {
                    return true;
                }
                pierceRemaining--;
            }
            return false;
        }

        private boolean cancelled() {
            return cancellation != null && cancellation.cancelled();
        }
    }
}
