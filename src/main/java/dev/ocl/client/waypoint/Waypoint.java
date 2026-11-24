package dev.ocl.client.waypoint;

public class Waypoint {
    public String world;   // мир / сервер
    public String dim;     // измерение
    public String name;
    public int x, y, z;
    public int color;
    public boolean visible = true;

    public Waypoint() {}

    public Waypoint(String world, String dim, String name, int x, int y, int z, int color) {
        this.world = world; this.dim = dim; this.name = name;
        this.x = x; this.y = y; this.z = z; this.color = color;
    }
}
