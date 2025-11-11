package com.worldmapper;

import java.util.List;

class RegionData {
    int regionId;
    int regionX;
    int regionY;
    long timestamp;
    List<TileData> tiles;
}

class TileData {
    int worldX;
    int worldY;
    int plane;
    int height;
    int renderLevel;
    int texture;
    int rgb;
    boolean hasModel;
    int modelFaceCount;
    boolean hasGroundItems;
    List<GameObjectData> gameObjects;
    WallObjectData wallObject;
    DecorativeObjectData decorativeObject;
    GroundObjectData groundObject;
}

class GameObjectData {
    int id;
    int x;
    int y;
    int plane;
    int orientation;
    String type;
}

class WallObjectData {
    int id;
    int orientation;
}

class DecorativeObjectData {
    int id;
}

class GroundObjectData {
    int id;
}