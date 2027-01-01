package com.palebuild;

import com.palebuild.Palette.Role;
import java.util.*;

/** Saf Java ev üretici (Bukkit'e bağlı değil).
 *  x: genişlik, y: yükseklik, z: derinlik. Ön cephe z=0, kuzeye bakar. */
public final class HouseGenerator {
    public enum Size {
        KUCUK(new int[]{9,11}, new int[]{7,9}),
        ORTA(new int[]{11,13,15}, new int[]{9,11}),
        BUYUK(new int[]{15,17,19}, new int[]{11,13});
        final int[] widths, depths;
        Size(int[] w, int[] d) { widths=w; depths=d; }
    }
    public enum Roof { GABLE, ALCAK, GAMBREL, SALTBOX }
    public enum Walls { KARISIK, TAS_ZEMIN, BANTLI, CERCEVELI }
    public record Pos(int x, int y, int z) {}
    public record House(Map<Pos,String> blocks, Roof roof, int width, int depth, int front, String shape) {}
    private record Piece(int y, char kind, boolean low) {}

    private static final String AIR = "air";

    private final Map<Pos,String> m = new LinkedHashMap<>();
    private final Random r;
    private final Palette p;
    private final int w, d, h, floors;
    private final Roof roof;
    private final Walls style;
    private final boolean ridgeZ, wing, wingRight, porch, leanTo, leanRight, balcony, chimney, lanterns, bushes;
    private final int winHeight;
    private final int[] postX, postZ;

    private HouseGenerator(Size s, int floors, long seed, Palette palette) {
        this.p = palette; this.floors = floors; this.h = 4*floors;
        r = new Random(seed);
        r.nextLong(); // yakın seed'ler birbirine benzemesin
        w = s.widths[r.nextInt(s.widths.length)];
        d = s.depths[r.nextInt(s.depths.length)];
        roof = Roof.values()[r.nextInt(Roof.values().length)];
        style = Walls.values()[r.nextInt(Walls.values().length)];
        ridgeZ = w <= 13 && r.nextInt(100) < 40;
        wing = !ridgeZ && w >= 11 && r.nextInt(100) < 55;
        wingRight = r.nextBoolean();
        porch = !wing && r.nextInt(100) < 50;
        leanTo = r.nextInt(100) < 45;
        // yan ek, cumbanın karşı tarafına
        leanRight = wing ? !wingRight : r.nextBoolean();
        balcony = floors >= 2 && !porch && r.nextInt(100) < 60;
        chimney = r.nextInt(100) < 70;
        lanterns = r.nextInt(100) < 80;
        bushes = r.nextInt(100) < 60;
        winHeight = r.nextInt(100) < 35 ? 2 : 1;
        postX = posts(w, true);
        postZ = posts(d, false);
    }

    public static House generate(Size s, int floors, long seed, Palette palette) {
        if (floors < 1 || floors > 3) throw new IllegalArgumentException("Kat 1-3 olmalı");
        HouseGenerator g = new HouseGenerator(s, floors, seed, palette);
        g.build();
        String shape = g.w+"x"+g.d+" "+g.roof+" "+g.style+(g.ridgeZ?" onden-catili":"")+(g.wing?" cumba":"")
                +(g.porch?" veranda":"")+(g.leanTo?" yan-ek":"")+(g.balcony?" balkon":"");
        int front = g.wing ? 4 : g.porch ? 2 : 1;
        return new House(g.m, g.roof, g.w, g.d, front, shape);
    }

    /** Direkler: köşeler + kapı çerçevesi, aralar en fazla 4 blok. */
    private static int[] posts(int len, boolean door) {
        TreeSet<Integer> t = new TreeSet<>(List.of(0, len-1));
        if (door) { t.add(len/2-2); t.add(len/2+2); }
        boolean added = true;
        while (added) {
            added = false;
            Integer prev = null;
            for (int v : new ArrayList<>(t)) {
                if (prev != null && v-prev > 5) { t.add((v+prev)/2); added = true; }
                prev = v;
            }
        }
        return t.stream().mapToInt(Integer::intValue).toArray();
    }

    private void set(int x, int y, int z, String b) { m.put(new Pos(x,y,z), b); }
    private String pick(Role role) { List<String> l = p.get(role); return l.get(r.nextInt(l.size())); }

    private static String pillar(String n, String axis) {
        boolean turns = n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_stem")
                || n.endsWith("_hyphae") || n.endsWith("_pillar") || n.endsWith("basalt") || n.endsWith("bamboo_block");
        return turns ? n+"[axis="+axis+"]" : n;
    }
    private String glass(boolean alongX) {
        String n = p.get(Role.CAM).get(0);
        if (!(n.endsWith("_pane") || n.endsWith("_bars"))) return n;
        return n + (alongX ? "[east=true,west=true]" : "[north=true,south=true]");
    }
    private String stairs(Role role, String facing, boolean top) {
        return Palette.family(pick(role))+"_stairs[facing="+facing+",half="+(top?"top":"bottom")+"]";
    }
    /** Giriş basamağı: temelin ilk bloğunun merdiveni. */
    private String step() {
        String f = Palette.family(p.get(Role.TEMEL).get(0));
        if (!(f.contains("cobblestone") || f.endsWith("brick") || f.equals("stone") || f.equals("andesite"))) f = "cobblestone";
        return f+"_stairs[facing=south,half=bottom]";
    }
    private String slab(Role role, String type) { return Palette.family(pick(role))+"_slab[type="+type+"]"; }
    private String leaves() {
        String n = pick(Role.BITKI);
        return n.endsWith("_leaves") ? n+"[persistent=true]" : n;
    }

    private void build() {
        floorsAndAir();
        walls();
        windowsAndDoor();
        mainRoof();
        if (balcony) balcony();
        if (wing) wing();
        if (porch) porch();
        if (leanTo) leanTo();
        if (bushes) bushes();
        if (lanterns) lanterns();
        if (chimney) chimney();
        if (!porch) set(w/2, 0, -1, step());
    }

    private void floorsAndAir() {
        for (int x=0; x<w; x++) for (int z=0; z<d; z++) {
            boolean edge = x==0 || x==w-1 || z==0 || z==d-1;
            set(x, 0, z, edge ? pick(Role.TEMEL) : pick(Role.ZEMIN));
            if (!edge) for (int y=1; y<=h; y++) set(x, y, z, y%4==0 && y<h ? pick(Role.ZEMIN) : AIR);
        }
    }

    private static boolean has(int[] a, int v) { for (int i : a) if (i==v) return true; return false; }

    private void walls() {
        for (int x=0; x<w; x++) for (int z : new int[]{0, d-1}) column(x, z, has(postX, x), "x");
        for (int z=1; z<d-1; z++) for (int x : new int[]{0, w-1}) column(x, z, has(postZ, z), "z");
    }

    private void column(int x, int z, boolean post, String axis) {
        boolean accent = style == Walls.KARISIK && r.nextInt(100) < 30;
        for (int y=1; y<=h; y++) {
            String b;
            if (post) b = pillar(pick(Role.DIREK), "y");
            else if (y%4==0) b = pillar(pick(Role.KIRIS), axis);
            else if (style == Walls.TAS_ZEMIN && y < 4) b = pick(Role.TEMEL);
            else if (accent || (style == Walls.BANTLI && y%4==1)) b = pillar(pick(Role.DESEN), "y");
            else b = pick(Role.DUVAR);
            set(x, y, z, b);
        }
    }

    private void windowsAndDoor() {
        int leanSide = leanTo ? (leanRight ? w-1 : 0) : -1;
        for (int f=0; f<floors; f++) {
            int y = 4*f + 2;
            for (int i=0; i+1<postX.length; i++) {
                int a=postX[i], b=postX[i+1];
                boolean doorBay = a < w/2 && b > w/2;
                if (!(doorBay && f==0)) window(a, b, y, 0, true);
                window(a, b, y, d-1, true);
            }
            for (int i=0; i+1<postZ.length; i++)
                for (int x : new int[]{0, w-1})
                    if (!(x==leanSide && f==0)) window(postZ[i], postZ[i+1], y, x, false);
        }
        int c = w/2;
        String door = p.get(Role.KAPI).get(0);
        set(c, 1, 0, door+"[facing=south,half=lower,hinge=left]");
        set(c, 2, 0, door+"[facing=south,half=upper,hinge=left]");
        set(c, 3, 0, pick(Role.DUVAR));
        // kapının iki yanı da duvar olsun
        for (int x : new int[]{c-1, c+1}) for (int y=1; y<=3; y++)
            set(x, y, 0, style == Walls.TAS_ZEMIN ? pick(Role.TEMEL) : pick(Role.DUVAR));
    }

    private void window(int a, int b, int y, int fixed, boolean alongX) {
        int len = b-a-1;
        if (len < 1) return;
        int n = len % 2 == 0 ? 2 : len >= 3 && winHeight == 1 ? 3 : 1;
        int start = a + 1 + (len-n)/2;
        for (int i=start-(style==Walls.CERCEVELI?1:0); i<start+n+(style==Walls.CERCEVELI?1:0); i++) {
            if (i <= a || i >= b) continue;
            boolean pane = i>=start && i<start+n;
            for (int dy=0; dy<winHeight; dy++) {
                String block = pane ? glass(alongX) : pillar(pick(Role.DESEN), "y");
                if (alongX) set(i, y+dy, fixed, block); else set(fixed, y+dy, i, block);
            }
        }
    }

    // --- Ana çatı. a: mahya boyunca, s: mahyaya dik ---
    private int span() { return ridgeZ ? w : d; }
    private int length() { return ridgeZ ? d : w; }
    private void put(int a, int s, int y, String b) { if (ridgeZ) set(s, y, a, b); else set(a, y, s, b); }

    private List<Piece> profile(int s) {
        List<Piece> out = new ArrayList<>();
        int sp = span(), front = s+1, back = sp-s, i = Math.min(front, back), mid = (sp+1)/2;
        boolean low = front <= back;
        switch (roof) {
            case GABLE -> out.add(new Piece(h+i, i==mid ? 'b' : 's', low));
            case ALCAK -> out.add(new Piece(h+1+i/2, i%2==0 ? 'b' : 't', low));
            case GAMBREL -> {
                int k = mid/2;
                if (i == 0) out.add(new Piece(h, 's', low));
                else if (i <= k) {
                    out.add(new Piece(h+2*i-1, 'd', low));
                    out.add(new Piece(h+2*i, 's', low));
                } else {
                    int j = i-k;
                    out.add(new Piece(h+2*k+1+(j-1)/2, j%2==1 ? 'b' : 't', low));
                }
            }
            case SALTBOX -> {
                int steep = (sp-1)/2;
                if (front <= steep) out.add(new Piece(h+front-1, 's', true));
                else out.add(new Piece(h+1+back/2, back%2==0 ? 'b' : 't', false));
            }
        }
        return out;
    }

    private void mainRoof() {
        int sp = span(), len = length();
        String up = ridgeZ ? "east" : "south", down = ridgeZ ? "west" : "north";
        for (int s=-1; s<=sp; s++) {
            List<Piece> col = profile(s);
            for (int a=-1; a<=len; a++) {
                boolean edge = a==-1 || a==len;
                boolean overWall = a==0 || a==len-1 || s==0 || s==sp-1;
                Role role = edge || s==-1 || s==sp ? Role.KENAR : Role.CATI;
                for (Piece q : col) {
                    String b = switch (q.kind()) {
                        case 's' -> stairs(role, q.low() ? up : down, false);
                        case 'b' -> slab(role, "bottom");
                        case 't' -> slab(role, overWall && !edge ? "double" : "top");
                        default -> slab(role, "double");
                    };
                    put(a, s, q.y(), b);
                }
                Piece first = col.get(0);
                if (edge && first.kind()=='s' && s>=0 && s<sp && first.y()>h)
                    put(a, s, first.y()-1, stairs(Role.KENAR, first.low() ? down : up, true));
            }
            if (s>=0 && s<sp) {
                int bottom = col.get(0).y();
                for (int y=h+1; y<bottom; y++)
                    for (int a : new int[]{0, len-1})
                        put(a, s, y, s==sp/2 ? pillar(pick(Role.DIREK), "y") : pick(Role.DUVAR));
            }
        }
        for (int s : new int[]{sp/2-1, sp/2+1})
            if (profile(s).get(0).y() > h+2)
                for (int a : new int[]{0, len-1}) put(a, s, h+2, glass(ridgeZ));
    }

    /** Öne çıkan, kendi çatısı olan 5 blokluk kanat. */
    private void wing() {
        int x0 = wingRight ? w-5 : 0;
        for (int dx=0; dx<5; dx++) for (int z=-3; z<=0; z++) {
            int x = x0+dx;
            boolean side = dx==0 || dx==4, face = z==-3;
            set(x, 0, z, side || face ? pick(Role.TEMEL) : pick(Role.ZEMIN));
            if (z==0) continue;
            for (int y=1; y<=4; y++) {
                String b = AIR;
                if (side && face) b = pillar(pick(Role.DIREK), "y");
                else if (side || face) b = y==4 ? pillar(pick(Role.KIRIS), face ? "x" : "z")
                        : style==Walls.TAS_ZEMIN ? pick(Role.TEMEL) : pick(Role.DUVAR);
                set(x, y, z, b);
            }
        }
        for (int dx=1; dx<=3; dx++) for (int dy=0; dy<winHeight; dy++) set(x0+dx, 2+dy, -3, glass(true));
        for (int dx=-1; dx<=5; dx++) {
            int i = Math.min(dx+1, 5-dx), x = x0+dx;
            for (int z=-4; z<=2; z++) {
                Role role = z==-4 || i==0 ? Role.KENAR : Role.CATI;
                String b = i==3 ? slab(role, "bottom") : stairs(role, dx<2 ? "east" : "west", false);
                Pos pos = new Pos(x, 4+i, z);
                String old = m.get(pos);
                // ana çatıyı delme
                if (z < -1 || old == null || old.equals(AIR)) m.put(pos, b);
            }
            for (int y=5; y<4+i; y++) set(x, y, -3, pick(Role.DUVAR));
        }
    }

    private void porch() {
        int c = w/2;
        String post = p.get(Role.KENAR).get(0);
        String fence = post.endsWith("_planks") ? Palette.family(post)+"_fence" : "cobblestone_wall";
        for (int x=c-2; x<=c+2; x++) {
            for (int z=-2; z<=-1; z++) {
                set(x, 0, z, pick(Role.TEMEL));
                set(x, 3, z, slab(Role.KENAR, "top"));
            }
        }
        for (int y=1; y<=2; y++) { set(c-2, y, -2, fence); set(c+2, y, -2, fence); }
        set(c, 0, -3, step());
    }

    private void balcony() {
        int c = w/2;
        String rail = p.get(Role.KENAR).get(0);
        String fence = rail.endsWith("_planks") ? Palette.family(rail)+"_fence" : "cobblestone_wall";
        for (int x=c-2; x<=c+2; x++) {
            set(x, 4, -1, slab(Role.KENAR, "top"));
            boolean side = x==c-2 || x==c+2;
            set(x, 5, -1, fence + (side ? "" : "[east=true,west=true]"));
        }
        set(c, 5, 0, p.get(Role.KAPI).get(0)+"[facing=south,half=lower,hinge=left]");
        set(c, 6, 0, p.get(Role.KAPI).get(0)+"[facing=south,half=upper,hinge=left]");
    }

    private void leanTo() {
        int z0 = d >= 9 ? 2 : 1, z1 = d-1-z0;
        for (int dx=0; dx<=3; dx++) {
            int x = leanRight ? w+dx : -1-dx;
            int roofY = dx==0 ? 4 : dx<3 ? 3 : 2;
            boolean top = dx==1 || dx==3;
            for (int z=z0-1; z<=z1+1; z++) {
                boolean rim = z<z0 || z>z1;
                boolean endWall = z==z0 || z==z1;
                boolean wallHere = dx<3 && !rim && (endWall || dx==2);
                set(x, roofY, z, slab(rim || dx==3 ? Role.KENAR : Role.CATI,
                        !top ? "bottom" : wallHere ? "double" : "top"));
                if (dx==3 || rim) continue;
                set(x, 0, z, wallHere ? pick(Role.TEMEL) : pick(Role.ZEMIN));
                int wallTop = dx==0 ? 3 : 2;
                for (int y=1; y<=wallTop; y++)
                    set(x, y, z, !wallHere ? AIR : dx==2 && endWall ? pillar(pick(Role.DIREK), "y") : pick(Role.DUVAR));
            }
        }
        set(leanRight ? w+2 : -3, 2, d/2, glass(false));
    }

    private void bushes() {
        for (int x=1; x<w-1; x++) {
            String above = m.get(new Pos(x, 2, 0));
            if (above != null && above.startsWith(p.get(Role.CAM).get(0)) && !m.containsKey(new Pos(x, 1, -1)))
                set(x, 1, -1, leaves());
        }
    }

    private void lanterns() {
        for (int x : new int[]{0, w-1}) {
            if (m.containsKey(new Pos(x, h-1, -1))) continue;
            for (int y=h; y<=h+3; y++) {
                if (!m.containsKey(new Pos(x, y, -1))) continue;
                for (int c=h; c<y; c++) set(x, c, -1, "iron_chain[axis=y]");
                set(x, h-1, -1, "lantern[hanging=true]");
                break;
            }
        }
    }

    private void chimney() {
        int x = r.nextBoolean() ? 2 : w-3;
        int z = d-3;
        int top = h;
        for (int y=h; y<h+14; y++) if (m.containsKey(new Pos(x, y, z))) top = y;
        top += 2;
        for (int y=h+1; y<=top; y++) set(x, y, z, pick(Role.BACA));
        set(x, top+1, z, "campfire[lit=true,facing=north]");
    }
}
