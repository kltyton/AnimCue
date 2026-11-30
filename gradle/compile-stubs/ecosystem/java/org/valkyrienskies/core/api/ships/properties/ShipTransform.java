package org.valkyrienskies.core.api.ships.properties;

import org.joml.Quaterniondc;
import org.joml.Vector3dc;

public interface ShipTransform {
    Vector3dc getPositionInWorld();
    Quaterniondc getShipToWorldRotation();
}
