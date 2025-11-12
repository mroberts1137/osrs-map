package com.worldmapper;

import java.util.List;

class RegionData {
    int regionId;
    int regionX;
    int regionY;
    long timestamp;
    List<TileData> tiles;
}

class RegionMetadata {
    int regionId;
    int regionX;
    int regionY;
    long timestamp;
    int tileCount;
}

class TileData {
    int x, y, z;  // World coordinates
    int height;
    int renderLevel;
    int texture;
    int rgb;
    boolean hasModel;
    int modelShape;
    int modelRotation;
    List<ObjectData> objects;
    ObjectData wall;
    ObjectData decoration;
    ObjectData groundObject;
}

class ObjectData {
    int id;
    int orientation;
}