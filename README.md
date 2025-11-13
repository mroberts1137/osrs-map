# World Mapper Data Schema Documentation

## Overview

The **World Mapper** plugin stores **OSRS world data** in a hierarchical JSON format.
Each region is saved as a **compressed JSON file** containing detailed information about tiles, terrain, and objects within that 64×64 tile region.

---

## Directory Structure

```
world-mapper-data/
├── metadata/
│   └── regions_metadata.json          # Index of all recorded regions
└── regions/
    ├── [regionX]/
    │   ├── region_[X]_[Y].json.gz    # Individual region data (compressed)
    │   ├── region_[X]_[Y].json.gz
    │   └── ...
    ├── [regionX]/
    │   └── ...
    └── ...
```

**Example:**

```
world-mapper-data/
├── metadata/
│   └── regions_metadata.json
└── regions/
    ├── 50/
    │   ├── region_50_40.json.gz
    │   ├── region_50_41.json.gz
    │   └── region_50_42.json.gz
    └── 51/
        └── region_51_40.json.gz
```

---

## File Formats

### Metadata File (`regions_metadata.json`)

Quick-lookup index containing summary information about all recorded regions.

* **Location:** `metadata/regions_metadata.json`
* **Format:** JSON array of region metadata objects (uncompressed)

```json
[
  {
    "regionId": 12850,
    "regionX": 50,
    "regionY": 50,
    "timestamp": 1699747200000,
    "tileCount": 4096
  },
  {
    "regionId": 12851,
    "regionX": 50,
    "regionY": 51,
    "timestamp": 1699747500000,
    "tileCount": 3842
  }
]
```

#### Metadata Fields

| Field     | Type    | Description                                            |           |
| --------- | ------- | ------------------------------------------------------ | --------- |
| regionId  | integer | Unique region identifier (`regionX << 8                | regionY`) |
| regionX   | integer | Region X coordinate (`worldX / 64`)                    |           |
| regionY   | integer | Region Y coordinate (`worldY / 64`)                    |           |
| timestamp | long    | Unix timestamp (milliseconds) when region was recorded |           |
| tileCount | integer | Number of tiles with data in this region               |           |

---

### Region Data Files (`region_[X]_[Y].json.gz`)

Detailed tile and object data for a specific region.

* **Location:** `regions/[regionX]/region_[regionX]_[regionY].json.gz`
* **Format:** GZIP-compressed JSON

#### Decompression Example (Java)

```java
try (InputStream fis = Files.newInputStream(regionFile);
     GZIPInputStream gzis = new GZIPInputStream(fis);
     Reader reader = new InputStreamReader(gzis)) {
    RegionData data = gson.fromJson(reader, RegionData.class);
}
```

#### Decompression Example (Python)

```python
import gzip
import json

with gzip.open('region_50_50.json.gz', 'rt') as f:
    data = json.load(f)
```

---

## Data Schema

### `RegionData` (Root Object)

Top-level object representing a complete region.

```json
{
  "regionId": 12850,
  "regionX": 50,
  "regionY": 50,
  "timestamp": 1699747200000,
  "tiles": [...]
}
```

| Field     | Type       | Description                             |
| --------- | ---------- | --------------------------------------- |
| regionId  | integer    | Unique region identifier                |
| regionX   | integer    | Region X coordinate                     |
| regionY   | integer    | Region Y coordinate                     |
| timestamp | long       | Recording timestamp (Unix milliseconds) |
| tiles     | TileData[] | Array of tile data objects              |

---

### `TileData`

Individual tile information including terrain and objects.

```json
{
  "x": 3200,
  "y": 3200,
  "z": 0,
  "renderLevel": 0,
  "texture": -1,
  "rgb": 6396,
  "hasModel": false,
  "objects": [...],
  "wall": {...},
  "decoration": {...},
  "groundObject": {...}
}
```

| Field        | Type         | Description           | Notes                           |
| ------------ | ------------ | --------------------- | ------------------------------- |
| x            | integer      | World X coordinate    | Absolute world coordinate       |
| y            | integer      | World Y coordinate    | Absolute world coordinate       |
| z            | integer      | Plane/height level    | 0–3 (ground to highest level)   |
| renderLevel  | integer      | Actual render height  | Accounts for bridges/overhangs  |
| texture      | integer      | Ground texture ID     | -1 = no texture, uses RGB color |
| rgb          | integer      | Ground color (RGB)    | Used when texture is -1         |
| hasModel     | boolean      | Has custom tile model | `true` = complex terrain shape  |
| objects      | ObjectData[] | Array of game objects | Walls, furniture, etc.          |
| wall         | ObjectData   | Wall object           | Doors, fences, etc.             |
| decoration   | ObjectData   | Decorative object     | Signs, torches, etc.            |
| groundObject | ObjectData   | Ground object         | Rugs, floor decorations         |

> **Note:** Object fields (`objects`, `wall`, `decoration`, `groundObject`) are only present if the **“Record Objects”** configuration option is enabled.

---

### `ObjectData`

Information about a specific game object.

```json
{
  "id": 1234,
  "orientation": 0
}
```

| Field       | Type    | Description     | Values                                 |
| ----------- | ------- | --------------- | -------------------------------------- |
| id          | integer | Game object ID  | Corresponds to OSRS object definitions |
| orientation | integer | Object rotation | 0–3 (0=South, 1=West, 2=North, 3=East) |

---

## Coordinate Systems

### World Coordinates

* **Range:** 0 to 16383 (theoretical maximum)
* **Common Range:** ~1500 to ~4000 for main OSRS world
* **Usage:** Absolute position in the game world

### Region Coordinates

* **Calculation:** `regionX = worldX >> 6` (divide by 64)
* **Region Size:** 64×64 tiles
* **Region ID:** `(regionX << 8) | regionY`

### Local Coordinates

* **Calculation:** `localX = worldX & 0x3F` (modulo 64)
* **Range:** 0–63 within a region

### Scene Coordinates

* **Base:** Client’s current `baseX` and `baseY`
* **Scene Size:** 104×104 tiles (loaded area)
* **Calculation:** `sceneX = worldX - baseX`

---

## Data Interpretation

### RGB Colors

The `rgb` field stores colors in OSRS’s **HSL-like format**.

Example:

```
rgb value: 6396
```

> This is **not** standard RGB. OSRS uses a custom color encoding that requires conversion for standard rendering.
> For 3D rendering software, decode using OSRS cache format documentation or existing libraries.

### Texture IDs

Texture IDs reference OSRS’s internal texture definitions:

* `-1`: No texture, use RGB color
* `0+`: Valid texture ID from game cache

> To render textures, extract them separately from the OSRS cache.

### Object IDs

* Each ID maps to a specific object type (door, tree, wall, etc.)
* Object models must be extracted from the cache for 3D rendering
* Some objects have multiple variants (different IDs for same visual)

### Orientation Values

* `0 = South (facing north)`
* `1 = West (facing east)`
* `2 = North (facing south)`
* `3 = East (facing west)`

> For 3D rendering: multiply by 90° for rotation angle.

---

## Usage Examples

### Finding All Tiles at a Specific World Location

```python
import gzip
import json

def get_tile(world_x, world_y, plane=0):
    region_x = world_x >> 6
    region_y = world_y >> 6
    
    filename = f"regions/{region_x}/region_{region_x}_{region_y}.json.gz"
    
    with gzip.open(filename, 'rt') as f:
        region_data = json.load(f)
    
    for tile in region_data['tiles']:
        if tile['x'] == world_x and tile['y'] == world_y and tile['z'] == plane:
            return tile
    
    return None

# Example: Get tile at Grand Exchange
tile = get_tile(3165, 3486, 0)
print(f"Ground color: {tile['rgb']}")
print(f"Has wall: {tile.get('wall') is not None}")
```

---

### Converting to 3D Mesh Data

```python
import gzip
import json

def region_to_mesh(region_x, region_y):
    """Convert region to vertex and face data for 3D rendering"""
    filename = f"regions/{region_x}/region_{region_x}_{region_y}.json.gz"
    
    with gzip.open(filename, 'rt') as f:
        region_data = json.load(f)
    
    vertices = []
    faces = []
    
    for tile in region_data['tiles']:
        x, y, z = tile['x'], tile['y'], tile['z']
        height = tile['renderLevel'] * 0.25  # Scale height appropriately
        
        # Create quad for tile (simplified)
        v_idx = len(vertices)
        vertices.extend([
            [x, height, y],
            [x+1, height, y],
            [x+1, height, y+1],
            [x, height, y+1]
        ])
        
        # Create two triangles
        faces.append([v_idx, v_idx+1, v_idx+2])
        faces.append([v_idx, v_idx+2, v_idx+3])
    
    return vertices, faces
```

---

### Extracting All Objects of a Specific Type

```python
def find_objects_by_id(object_id):
    """Find all instances of a specific object across all regions"""
    import os
    import gzip
    import json
    
    results = []
    
    for root, dirs, files in os.walk("regions"):
        for file in files:
            if file.endswith('.json.gz'):
                filepath = os.path.join(root, file)
                
                with gzip.open(filepath, 'rt') as f:
                    region_data = json.load(f)
                
                for tile in region_data['tiles']:
                    # Check regular objects
                    if tile.get('objects'):
                        for obj in tile['objects']:
                            if obj['id'] == object_id:
                                results.append({
                                    'x': tile['x'],
                                    'y': tile['y'],
                                    'z': tile['z'],
                                    'orientation': obj['orientation']
                                })
                    
                    # Check walls, decorations, ground objects
                    for obj_type in ['wall', 'decoration', 'groundObject']:
                        obj = tile.get(obj_type)
                        if obj and obj['id'] == object_id:
                            results.append({
                                'x': tile['x'],
                                'y': tile['y'],
                                'z': tile['z'],
                                'type': obj_type,
                                'orientation': obj.get('orientation', 0)
                            })
    
    return results

# Example: Find all ladders (example ID)
ladders = find_objects_by_id(1755)
print(f"Found {len(ladders)} ladders")
```

---

### Generating a 2D Height Map

```python
import numpy as np
from PIL import Image
import gzip
import json

def create_heightmap(region_x, region_y):
    """Generate a grayscale heightmap image"""
    filename = f"regions/{region_x}/region_{region_x}_{region_y}.json.gz"
    
    with gzip.open(filename, 'rt') as f:
        region_data = json.load(f)
    
    # Initialize 64x64 heightmap for each plane
    heightmaps = [np.zeros((64, 64)) for _ in range(4)]
    
    for tile in region_data['tiles']:
        local_x = tile['x'] & 0x3F
        local_y = tile['y'] & 0x3F
        plane = tile['z']
        height = tile['renderLevel']
        
        heightmaps[plane][local_y, local_x] = height
    
    # Normalize and convert to image (plane 0 only)
    heightmap = heightmaps[0]
    heightmap = (heightmap - heightmap.min()) / (heightmap.max() - heightmap.min() + 1e-6)
    heightmap = (heightmap * 255).astype(np.uint8)
    
    img = Image.fromarray(heightmap)
    img.save(f'heightmap_{region_x}_{region_y}.png')
    
    return heightmap
```

---

## Data Completeness

### ✅ What is Recorded

* Ground terrain (colors, textures)
* Tile heights and render levels
* Wall objects (doors, fences, walls)
* Decorative objects (signs, torches, details)
* Ground objects (rugs, floor decorations)
* Game objects (furniture, trees, rocks)
* Object orientations

### ❌ What is NOT Recorded

* NPCs (dynamic, moving)
* Other players
* Ground items (temporary)
* Object models (must extract from cache)
* Texture images (must extract from cache)
* Lighting information
* Water animations
* Dynamic elements (fires, flowing water)

---

## Data Versioning

* **Current schema version:** `1.0`
* Future versions will maintain backward compatibility.

---

## Performance Considerations

### File Sizes

* Uncompressed region: ~200–500 KB
* Compressed region: ~20–80 KB
* Compression ratio: ~90% reduction
* Full OSRS world: ~400–600 regions = ~20–40 MB compressed

### Loading Recommendations

* Load regions **on-demand**
* Cache frequently accessed regions
* Use metadata for **quick lookups**

---

## Integration with External Tools

### Blender

Import regions as mesh objects with material properties derived from RGB/texture data.

### Unity / Unreal

Parse JSON data and instantiate terrain chunks with appropriate materials and prefabs.

### Analysis Tools

Query JSON data for mapping, statistics, or pathfinding.

---

## Additional Resources

* **OSRS Cache Format:** RuneLite cache library documentation
* **Object Definitions:** OSRS Wiki API
* **Coordinate Systems:** RuneLite coordinate utilities

---

## Version History

| Version | Date | Changes                |
| ------- | ---- | ---------------------- |
| 1.0     | 2024 | Initial schema release |