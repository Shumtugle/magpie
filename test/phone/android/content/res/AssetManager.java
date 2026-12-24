package android.content.res;

/** For the stand: the tree's own assets; the language module as the build puts it. */
public final class AssetManager {
    private final String tree;
    public AssetManager(String tree) { this.tree = tree; }
    public String[] list(String name) { return new java.io.File(tree, name).list(); }
    public java.io.InputStream open(String name) throws java.io.IOException {
        return new java.io.FileInputStream(name.startsWith("modules/") ? tree + "/" + name : tree + "/assets/" + name);
    }
}
