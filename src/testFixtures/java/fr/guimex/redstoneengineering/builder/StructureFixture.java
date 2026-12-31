package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.NonNull;

/** Repère local des quatre montages R04. A et B désignent la poudre. */
public record StructureFixture(int shape,int width,@NonNull Direction forward,@NonNull BlockPos a) {
    public @NonNull Direction side() { return forward.getClockWise(); }
    public int pitch() { return shape==2?3:2; }
    public @NonNull BlockPos b() {
        return switch (shape) {
            case 1 -> a.above(48);
            case 2 -> a.below(24);
            case 3 -> a.relative(forward,24).below(20);
            case 4 -> a.relative(forward,23).relative(side()).above(20);
            default -> throw new IllegalArgumentException();
        };
    }
    public @NonNull BlockPos port(boolean output,int bit) {
        return (output?b():a).relative(shape<=2?side():Direction.UP,pitch()*bit);
    }
    public Config config() {
        var axis=shape<=2?Layout.valueOf(side().name()):Layout.UP;
        return new Config(width,32,axis,axis,pitch(),2,Mode.COMPACT,true,true,true,
                new Finish(Material.WOOL,shape<=2?DyeColor.PURPLE:DyeColor.LIGHT_GRAY),
                Map.of(),null,null,false);
    }
}
