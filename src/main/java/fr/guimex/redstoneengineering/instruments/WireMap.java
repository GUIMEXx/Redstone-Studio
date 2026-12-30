package fr.guimex.redstoneengineering.instruments;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Graphe horizontal des seuls fils choisis par le joueur. Les voisins non sondés restent inconnus. */
public final class WireMap {
    private WireMap() {}

    public record Point(int x, int y, int z, boolean wire) {
        private boolean touches(Point other) {
            return wire && other.wire && y == other.y && Math.abs(x-other.x)+Math.abs(z-other.z)==1;
        }
    }

    /** Plus court chemin entre les deux premières sondes. Une liste vide ne prouve pas l'isolement. */
    public static List<Integer> path(List<Point> points) {
        if (points.size()<2) return List.of();
        int[] previous=new int[points.size()];
        Arrays.fill(previous,-1);
        previous[0]=0;
        var todo=new ArrayDeque<Integer>();
        todo.add(0);
        while (!todo.isEmpty()) {
            int from=todo.removeFirst();
            if (from==1) {
                var route=new ArrayList<Integer>();
                for (int i=1;i!=0;i=previous[i]) route.add(i);
                route.add(0);
                Collections.reverse(route);
                return List.copyOf(route);
            }
            for (int to=1;to<points.size();to++) {
                if (previous[to]==-1 && points.get(from).touches(points.get(to))) {
                    todo.addLast(to);
                    previous[to]=from;
                }
            }
        }
        return List.of();
    }
}
