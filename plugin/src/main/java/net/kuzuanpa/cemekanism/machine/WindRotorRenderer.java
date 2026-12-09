package net.kuzuanpa.cemekanism.machine;

import net.kuzuanpa.cemekanism.platform.BukkitItems;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 风力发电机的独立叶片层。方块模型只保留塔身/机舱，叶片由 ItemDisplay 绕轮毂旋转。
 */
final class WindRotorRenderer {

    /** 塔顶轮毂：原版模型轮毂在塔身 4.5 格处，底座贴方块底面。 */
    private static final double HUB_HEIGHT = 4.5;
    /** 轮毂平面在方块前缘内侧 2px：相对方块中心偏移 0.375 格。 */
    private static final double HUB_FORWARD = 0.375;
    private static final float SPIN_DEGREES_PER_TICK = 6.0f;
    private static final int SPIN_UPDATE_INTERVAL = 2;
    // 给客户端留出两刻余量，下一次同步有延迟时，叶片仍在转动。
    private static final int SPIN_INTERPOLATION_DURATION = 4;

    private final MachineBlockEntityController controller;
    private BukkitTask animationTask;
    private ItemDisplay display;
    private float angle;

    WindRotorRenderer(MachineBlockEntityController controller) {
        this.controller = controller;
    }

    void start() {
        if (this.animationTask != null) {
            return;
        }
        spawn();
        // 机器调度器可能推迟任务，叶片动画按固定的服务端刻间隔更新。
        this.animationTask = Bukkit.getScheduler().runTaskTimer(this.controller.plugin(), this::tick,
                SPIN_UPDATE_INTERVAL, SPIN_UPDATE_INTERVAL);
    }

    private void spawn() {
        // 实体区块暂停追踪时，Paper 会让 isValid() 返回 false，但实体还活着。
        if (this.display != null && !this.display.isDead()) {
            return;
        }
        World world = controller.world();
        if (world == null) {
            return;
        }
        float yaw = yaw();
        // 与塔身同一条旋转链：外观 yaw + item_display 自带的 180°。
        Vector3f hub = new Quaternionf().rotationY((float) Math.toRadians(yaw + 180.0f))
                .transform(new Vector3f(0.0f, 0.0f, (float) -HUB_FORWARD));
        double x = controller.x() + 0.5 + hub.x;
        double z = controller.z() + 0.5 + hub.z;
        Location at = new Location(world, x, controller.y() + HUB_HEIGHT, z);
        this.display = world.spawn(at, ItemDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setGravity(false);
            entity.setBillboard(ItemDisplay.Billboard.FIXED);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            entity.setInterpolationDuration(SPIN_INTERPOLATION_DURATION);
            entity.setTeleportDuration(0);
            entity.setViewRange(1.0f);
            ItemStack stack = BukkitItems.create("mek:render/wind_blades");
            if (stack != null) {
                entity.setItemStack(stack);
            }
            entity.setTransformation(transform(yaw));
        });
    }

    private void tick() {
        if (this.display == null || this.display.isDead()) {
            spawn();
            return;
        }
        if (!this.display.isValid() || !active()) {
            return;
        }
        this.angle = (this.angle + SPIN_DEGREES_PER_TICK * SPIN_UPDATE_INTERVAL) % 360.0f;
        this.display.setInterpolationDelay(0);
        this.display.setTransformation(transform(yaw()));
    }

    private boolean active() {
        World world = controller.world();
        return world != null
                && !GeneratorEnvironment.noWindDimension(world)
                && GeneratorEnvironment.windTopOpen(world, controller.x(), controller.y(), controller.z());
    }

    private Transformation transform(float yaw) {
        Quaternionf rotation = new Quaternionf()
                .rotationY((float) Math.toRadians(yaw))
                .rotateZ((float) Math.toRadians(this.angle));
        return new Transformation(new Vector3f(), rotation, new Vector3f(2.0f, 2.0f, 2.0f), new Quaternionf());
    }

    /** 与方块外观的 rotation 保持一致；item_display 自身还会再转 180°。 */
    private float yaw() {
        return switch (controller.facing()) {
            case NORTH -> 180.0f;
            case SOUTH -> 0.0f;
            case EAST -> 90.0f;
            case WEST -> 270.0f;
            default -> 0.0f;
        };
    }

    void stop() {
        if (this.animationTask != null) {
            this.animationTask.cancel();
            this.animationTask = null;
        }
        ItemDisplay previous = this.display;
        this.display = null;
        if (previous != null && !previous.isDead()) {
            previous.remove();
        }
    }
}
