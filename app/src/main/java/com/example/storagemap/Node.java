package com.example.storagemap;

import java.util.ArrayList;
import java.util.List;

class Node {
    final String name;
    final String path;
    final boolean isDir;
    final boolean other; // сводный блок "Прочее"
    long size;
    Node parent;
    final List<Node> children = new ArrayList<>();

    Node(String name, String path, boolean isDir, Node parent, boolean other) {
        this.name = name;
        this.path = path;
        this.isDir = isDir;
        this.parent = parent;
        this.other = other;
    }

    void removeFromParent() {
        if (parent == null) return;
        parent.children.remove(this);
        for (Node p = parent; p != null; p = p.parent) {
            p.size -= size;
        }
        parent = null;
    }
}
