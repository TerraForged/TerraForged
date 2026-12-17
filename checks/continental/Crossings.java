import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

public class Crossings {
    public static void main(String[] args) {
        for(int seed:new int[]{846731092,-17359241,0}) {
            DrainagePlanner planner=new DrainagePlanner(new ContinentalField());
            Map<Long,Integer> cells=new HashMap<>();
            int crossings=0,edges=0;
            for(int tz=-4;tz<=4;tz++)for(int tx=-4;tx<=4;tx++) {
                DrainageTile tile=planner.get(seed,tx*32,tz*32);
                for(int z=0;z<32;z++)for(int x=0;x<32;x++) {
                    int i=tile.index(tx*32+x,tz*32+z),p=tile.parent(i);
                    if(p<0||tile.ocean(i)||tile.flow(i)<8)continue;
                    int ax=tile.gridX(i),az=tile.gridZ(i),bx=tile.gridX(p),bz=tile.gridZ(p);
                    if(ax==bx||az==bz)continue;
                    edges++;
                    long key=(long)Math.min(ax,bx)<<32 | Math.min(az,bz)&0xffffffffL;
                    int bit=(ax-bx)*(az-bz)>0?1:2;
                    int prior=cells.getOrDefault(key,0);
                    if(prior!=0&&(prior&bit)==0)crossings++;
                    cells.put(key,prior|bit);
                }
            }
            System.out.println("seed="+seed+" activeDiagonalEdges="+edges+" crossingCells="+crossings);
            if(crossings!=0)throw new AssertionError("Active drainage diagonals cross without a junction");
        }
    }
}
