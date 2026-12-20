package com.molox.pointyourdestination;

/**
 * Backend-neutral result for a successful distant raycast. This release only
 * uses it to place waypoints; any future UI can consume the same result instead
 * of casting a second ray.
 *
 * @param backend logical backend name ("voxy" or "distant_horizons")
 * @param x target block X coordinate
 * @param y target block Y coordinate
 * @param z target block Z coordinate
 * @param distance distance along the viewed ray to the entry of the hit cell
 * @param approximate true when the hit is a coarse LOD voxel rather than a level-0 block
 * @param lodLevel Voxy storage level 0..4, or -1 when the backend does not expose one
 */
record RaycastResult(String backend, int x, int y, int z, double distance, boolean approximate, int lodLevel) {
}
