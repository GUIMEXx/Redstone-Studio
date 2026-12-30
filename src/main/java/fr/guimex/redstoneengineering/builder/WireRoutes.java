package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.NonNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/** Recherche bornée sur des supports existants. Un pas horizontal peut aussi monter ou descendre. */
final class WireRoutes {
    private WireRoutes() {}

    /** Un pas plan ou une marche par case. Le sens A vers B est conservé même en descente. */
    static List<BlockPos> steps(BlockPos start, BlockPos end) {
        int dx = end.getX() - start.getX(), dy = end.getY() - start.getY(), dz = end.getZ() - start.getZ();
        int length = Math.abs(dx) + Math.abs(dz);
        if (dx != 0 && dz != 0 || length < Math.abs(dy) || length >= 128) return List.of();
        if (length == 0) return List.of(start);
        var result = new ArrayList<BlockPos>();
        for (int i = 0; i <= length; i++) result.add(start.offset(Integer.signum(dx) * i,
                Integer.signum(dy) * (i * Math.abs(dy) / length), Integer.signum(dz) * i));
        return List.copyOf(result);
    }

    /** Une ligne commence par une puissance de 15. Un relais remplace un fil sur un tronçon droit et plan. */
    record Route(List<BlockPos> path, List<Integer> repeaters) {
        boolean valid() { return !path.isEmpty(); }
        int powder() { return path.size() - repeaters.size(); }
        boolean betterThan(Route other) {
            if (!valid()) return false;
            if (!other.valid()) return true;
            if (repeaters.size() != other.repeaters.size()) return repeaters.size() < other.repeaters.size();
            if (path.size() != other.path.size()) return path.size() < other.path.size();
            return BuilderServer.turns(path) < BuilderServer.turns(other.path);
        }
    }

    static Route evaluate(List<BlockPos> path) {
        var invalid = new Route(List.of(), List.of());
        if (path.size() > 128) return invalid;
        // Une boucle qui se touche court-circuiterait le point de passage ou les relais.
        for (int i = 0; i < path.size(); i++) for (int j = i + 2; j < path.size(); j++) {
            var delta = path.get(i).subtract(Objects.requireNonNull(path.get(j)));
            if (Math.abs(delta.getY()) <= 1 && Math.abs(delta.getX()) + Math.abs(delta.getZ()) <= 1) return invalid;
        }
        var repeaters = new ArrayList<Integer>();
        int start = 0;
        while (path.size() - start > 15) {
            int i = Math.min(start + 15, path.size() - 2);
            while (i > start) {
                var current = Objects.requireNonNull(path.get(i));
                var previous = current.subtract(Objects.requireNonNull(path.get(i - 1)));
                if (previous.getY() == 0 && previous.equals(path.get(i + 1).subtract(current))) break;
                i--;
            }
            if (i <= start) return invalid;
            repeaters.add(i);
            start = i + 1;
        }
        return new Route(List.copyOf(path), List.copyOf(repeaters));
    }

    static Route route(@NonNull BlockPos start, @NonNull BlockPos end, BlockPos via, Predicate<BlockPos> free,
                       Predicate<BlockPos> clearance, boolean preferZ) {
        if (via == null || start.equals(via) || end.equals(via))
            return evaluate(path(start, end, free, clearance, preferZ));
        var first = path(start, via, free, clearance, preferZ);
        if (first.isEmpty()) return evaluate(List.of());
        var second = path(via, end, p -> (p.equals(via) || !first.contains(p)) && free.test(p), clearance, preferZ);
        if (second.isEmpty()) return evaluate(List.of());
        var combined = new ArrayList<>(first);
        combined.addAll(second.subList(1, second.size()));
        return evaluate(combined);
    }

    static List<BlockPos> path(@NonNull BlockPos start, @NonNull BlockPos end, Predicate<BlockPos> free,
                               Predicate<BlockPos> clearance, boolean preferZ) {
        if (!free.test(start) || !free.test(end)) return List.of();
        var queue = new ArrayDeque<BlockPos>();
        var previous = new HashMap<BlockPos, BlockPos>();
        queue.add(start);
        previous.put(start, start);
        var order = preferZ ? List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)
                : List.of(Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH);
        while (!queue.isEmpty() && previous.size() <= 512) {
            var current = queue.removeFirst();
            if (current.equals(end)) {
                var result = new ArrayList<BlockPos>();
                while (!current.equals(start)) {
                    result.add(current);
                    current = previous.get(current);
                }
                result.add(start);
                Collections.reverse(result);
                return List.copyOf(result);
            }
            for (var dir : order) {
                for (int dy : new int[]{0, 1, -1}) {
                    var next = current.relative(Objects.requireNonNull(dir)).above(dy);
                    if (previous.containsKey(next) || !free.test(next)) continue;
                    if (dy != 0 && !clearance.test((dy > 0 ? current : next).above())) continue;
                    previous.put(next, current);
                    queue.add(next);
                }
            }
        }
        return List.of();
    }

    static int contacts(List<BlockPos> first, List<BlockPos> second) {
        return collisions(first,second).pairs();
    }

    record Collisions(int pairs,List<BlockPos> positions) {}

    static Collisions collisions(List<BlockPos> first,List<BlockPos> second) {
        var positions=new java.util.LinkedHashSet<BlockPos>();
        int count = 0;
        for (var a : first) for (var b : second) {
            long dx = (long) a.getX() - b.getX(), dz = (long) a.getZ() - b.getZ();
            if (Math.abs(dx) + Math.abs(dz) <= 1 && Math.abs((long)a.getY() - b.getY()) <= 1) {
                count++;
                positions.add(a);
                positions.add(b);
            }
        }
        return new Collisions(count,List.copyOf(positions));
    }

    /** Lignes orientées dans l'ordre des bits, séparées par une colonne vide. */
    static List<BlockPos> bus(@NonNull BlockPos start, @NonNull BlockPos end, int width) {
        if (width < 1 || width > 8 || start.getY() != end.getY()
                || start.getX() != end.getX() && start.getZ() != end.getZ()) return List.of();
        int length = start.distManhattan(end) + 1;
        if (length < 1 || length > 128) return List.of();
        var result = new ArrayList<BlockPos>();
        int dx = Integer.compare(end.getX(), start.getX());
        int dz = Integer.compare(end.getZ(), start.getZ());
        if (dx == 0 && dz == 0) dx = 1;
        for (int bit = 0; bit < width; bit++) {
            for (int i = 0; i < length; i++) result.add(start.offset(dx * i - dz * bit * 2, 0, dz * i + dx * bit * 2));
        }
        return List.copyOf(result);
    }
}
