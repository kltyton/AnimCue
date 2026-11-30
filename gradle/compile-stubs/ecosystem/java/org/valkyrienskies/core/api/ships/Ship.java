package org.valkyrienskies.core.api.ships;

import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public interface Ship {
    long getId();
    ShipTransform getTransform();
    Vector3dc getVelocity();
}
