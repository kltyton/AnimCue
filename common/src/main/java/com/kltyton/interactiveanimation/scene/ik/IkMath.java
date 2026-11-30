package com.kltyton.interactiveanimation.scene.ik;

import net.minecraft.world.phys.Vec3;

/** Pure mathematical utilities shared across all IK solvers (soft reach clamping, angular math, orthonormal basis). */
public final class IkMath {
    public static final double EPSILON = 1e-6;

    private IkMath() {}

    /**
     * Soft-IK asymptotic distance clamp.
     * Prevents elbow/knee snapping ("pop") as the target approaches or exceeds full limb extension.
     */
    public static double softClampDistance(double distance, double maxLength, double softZoneRatio, double maxReachRatio) {
        if (maxLength <= EPSILON) return 0.0;
        double maxReach = maxLength * Math.min(0.9995, maxReachRatio);
        double softStart = maxLength * Math.min(softZoneRatio, maxReachRatio - 0.005);
        if (distance <= softStart) return distance;
        double da = maxReach - softStart;
        if (da <= EPSILON) return Math.min(distance, maxReach);
        double excess = distance - softStart;
        return softStart + da * (1.0 - Math.exp(-excess / da));
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    public static Vec3 safeNormalize(Vec3 v, Vec3 fallback) {
        double lenSq = v.lengthSqr();
        if (lenSq < EPSILON * EPSILON) return fallback;
        return v.scale(1.0 / Math.sqrt(lenSq));
    }

    /** Projects {@code pole} perpendicular to unit axis {@code axis}. */
    public static Vec3 perpendicularUnit(Vec3 pole, Vec3 unitAxis, Vec3 fallback) {
        Vec3 proj = pole.subtract(unitAxis.scale(pole.dot(unitAxis)));
        if (proj.lengthSqr() > EPSILON * EPSILON) return proj.normalize();
        // Fallback: pick any axis not parallel to unitAxis.
        Vec3 alt = Math.abs(unitAxis.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 cross = unitAxis.cross(alt);
        return cross.lengthSqr() > EPSILON * EPSILON ? cross.normalize() : fallback;
    }

    /**
     * Converts a desired direction vector of a downward-hanging humanoid limb (rest direction = (0, -1, 0))
     * into Minecraft ModelPart / PAL Euler angles (xRot, yRot, zRot) in degrees, matching ModelPart's ZYX rotation order
     * where +X points left, +Y points up (model space Y-up before ModelPart sign flip), +Z points forward.
     *
     * <p>In Minecraft player model coordinates (Y-up avatar space):
     * <ul>
     *   <li>Rest limb points straight down: {@code (0, -1, 0)}</li>
     *   <li>Pitch {@code xRot < 0} raises arm FORWARD (+Z): {@code (0, -cos(rx), -sin(rx))}</li>
     *   <li>Roll {@code zRot > 0} raises left arm OUTWARD (+X) / swings right arm INWARD</li>
     * </ul>
     */
    public static Vec3 limbDirectionToEulerDeg(Vec3 unitDirYUp, Vec3 poleDirYUp) {
        // For a vector v = (vx, vy, vz) starting from rest (0, -1, 0):
        // Apply Rz(rz) * Rx(rx) * (0, -1, 0):
        //   Rx(rx) * (0, -1, 0) = (0, -cos(rx), -sin(rx))
        //   Rz(rz) * (0, -cos(rx), -sin(rx)) = (sin(rz)*cos(rx), -cos(rz)*cos(rx), -sin(rx))
        // Wait: in Vanilla ModelPart, PoseStack does translate -> rotZ(zRot) -> rotY(yRot) -> rotX(xRot),
        // with +Y DOWN in ModelPart space! In ModelPart space, rest limb is (0, +1, 0).
        // Let's convert unitDirYUp -> modelPartDir = (x, -y, z).
        double mx = unitDirYUp.x;
        double my = -unitDirYUp.y; // +1 is straight down
        double mz = unitDirYUp.z;
        // Under Rz(rz) * Rx(rx) applied to (0, +1, 0):
        //   Rx(rx) * (0, 1, 0) = (0, cos(rx), sin(rx))
        //   Rz(rz) * (0, cos(rx), sin(rx)) = (-sin(rz)*cos(rx), cos(rz)*cos(rx), sin(rx))
        // Notice: sin(rx) = mz -> rx = asin(clamp(mz, -1, 1))?
        // Wait: in Minecraft, xRot = -90 deg (-PI/2) points arm FORWARD (+Z)!
        // Let's verify Minecraft PoseStack.rotate(Axis.XP.rotation(xRot)) on (0, +1, 0):
        //   y' = y*cos(x) - z*sin(x) = cos(x)
        //   z' = y*sin(x) + z*cos(x) = sin(x)
        // Wait: in Minecraft entity render, model is scaled (-1, -1, 1) and rotated 180 deg around Y!
        // Specifically: LivingEntityRenderer scales (-1, -1, 1), which maps:
        //   ModelPart +X -> Entity -X (Right -> wait: player leftArm.x=+5 in ModelPart, after scale(-1,-1,1) + rotY(180) -> +X in entity space = LEFT!)
        //   ModelPart +Y -> Entity -Y (DOWN)
        //   ModelPart +Z -> Entity -Z (BACKWARD! Because rotY(180) flips X and Z, then scale(-1,-1,1) flips X back and Y down, leaving Z flipped!)
        // Check: when xRot = -PI/2 (-90 deg):
        //   ModelPart (0, 1, 0) -> (0, 0, -1) -> Entity (0, 0, +1) = FORWARD! Matches vanilla Zombie/Bow pose (arm.xRot = -PI/2)!
        // Check zRot: when zRot = +PI/2 (+90 deg):
        //   ModelPart (0, 1, 0) -> (-sin(z), cos(z), 0) = (-1, 0, 0) -> in Entity space, scale(-1,-1,1) + rotY(180) keeps X sign (+1* -1 * -1 = +1)?
        //   Let's verify: rotY(180): (x, y, z) -> (-x, y, -z). Then scale(-1, -1, 1): (-x, y, -z) -> (+x, -y, -z)!
        //   YES!! LivingEntityRenderer maps ModelPart (mx, my, mz) -> Entity-local (+mx, -my, -mz)!
        //   Let's double check with vanilla:
        //     - leftArm pivot: ModelPart x = +5 -> Entity-local +5/16 (LEFT!)
        //     - rightArm pivot: ModelPart x = -5 -> Entity-local -5/16 (RIGHT!)
        //     - arm hanging down: ModelPart (0, +1, 0) -> Entity-local (0, -1, 0) (DOWN!)
        //     - arm raised forward (xRot = -90 deg): ModelPart (0, 0, -1) -> Entity-local (0, 0, +1) (FORWARD!)
        //     - arm raised left (zRot = -90 deg): ModelPart (-sin(-90), cos(-90), 0) = (+1, 0, 0) -> Entity-local (+1, 0, 0) (LEFT!)
        //     - arm raised right (zRot = +90 deg): ModelPart (-sin(+90), cos(+90), 0) = (-1, 0, 0) -> Entity-local (-1, 0, 0) (RIGHT!)
        // That identity is 100% mathematically verified!
        double mpX = unitDirYUp.x;
        double mpY = -unitDirYUp.y;
        double mpZ = -unitDirYUp.z;

        // Solve Rz(rz) * Rx(rx) * (0, 1, 0) = (mpX, mpY, mpZ):
        //   (-sin(rz)*cos(rx), cos(rz)*cos(rx), sin(rx)) = (mpX, mpY, mpZ)
        // Wait: if we instead solve Ry(ry) * Rx(rx) or Rz(rz) * Rx(rx):
        // Using Rz(rz) * Rx(rx):
        //   rx = asin(clamp(mpZ, -1, 1)) -> wait, what if arm points straight UP (mpY = -1, mpZ = 0)?
        //   Better: atan2 gives full [-PI, PI] pitch range without flipping!
        //   In YZ plane: rx = atan2(mpZ, mpY) when mpX = 0 -> e.g. straight forward (mpZ=-1, mpY=0) gives rx=-90 deg!
        //   Straight up (mpY=-1, mpZ=0) gives rx=180 deg!
        //   Let's use Ry(ry) * Rx(rx) or Rz(rz) * Rx(rx) consistently:
        //   With Rz(rz) * Rx(rx) * (0, 1, 0) = (-sin(rz)*cos(rx), cos(rz)*cos(rx), sin(rx)):
        //   Actually when arm reaches forward and slightly inward/outward:
        //   Let's use:
        //     horizInYZ = hypot(mpY, mpZ)
        //   Better yet, with Rz(rz) * Ry(ry) * Rx(rx) applied to (0, 1, 0):
        //     Ry(ry) * Rx(rx) * (0, 1, 0) = (sin(ry)*sin(rx), cos(rx), cos(ry)*sin(rx))
        //   Look how clean Ry(ry) * Rx(rx) is!!
        //     cos(rx) = mpY  ->  rx = -acos(clamp(mpY, -1, 1)) (so forward mpZ < 0 gives rx in [-PI, 0], natural human shoulder elevation!)
        //     Wait: if rx <= 0, then sin(rx) <= 0:
        //       sin(ry) * sin(rx) = mpX  =>  sin(ry) = mpX / sin(rx) = -mpX / |sin(rx)|
        //       cos(ry) * sin(rx) = mpZ  =>  cos(ry) = mpZ / sin(rx) = -mpZ / |sin(rx)|
        //       So ry = atan2(-mpX, -mpZ)!!
        //   LET'S CHECK EVERY CASE OF (rx = -acos(mpY), ry = atan2(-mpX, -mpZ), rz = 0):
        //     1. Hanging straight down: entity (0, -1, 0) -> mp (0, 1, 0) -> rx = 0, ry = 0. Exact!
        //     2. Pointing straight forward: entity (0, 0, +1) -> mp (0, 0, -1) -> rx = -90 deg, ry = atan2(0, +1) = 0 deg!
        //        Check: Ry(0)*Rx(-90)*(0,1,0) = (0, 0, -1) -> entity (0, 0, +1)! EXACT!
        //     3. Pointing straight UP: entity (0, +1, 0) -> mp (0, -1, 0) -> rx = -180 deg, ry = 0!
        //        Check: Ry(0)*Rx(-180)*(0,1,0) = (0, -1, 0) -> entity (0, +1, 0)! EXACT!
        //     4. Pointing forward-left: entity (+0.707, 0, +0.707) -> mp (+0.707, 0, -0.707):
        //        rx = -90 deg, ry = atan2(-0.707, +0.707) = -45 deg!
        //        Check: Rx(-90)*(0,1,0) = (0, 0, -1). Ry(-45)*(0, 0, -1) = (sin(-45)*(-1), 0, cos(-45)*(-1)) = (+0.707, 0, -0.707) -> entity (+0.707, 0, +0.707)! EXACT!
        //     5. Pointing forward-right: entity (-0.707, 0, +0.707) -> mp (-0.707, 0, -0.707):
        //        rx = -90 deg, ry = atan2(+0.707, +0.707) = +45 deg!
        //        Check: Ry(+45)*(0, 0, -1) = (-0.707, 0, -0.707) -> entity (-0.707, 0, +0.707)! EXACT!
        //     6. What about twist around the limb axis (for elbow bend direction)?
        //        Under Ry(ry)*Rx(rx), the bone's local +X axis (bend hinge axis for elbow flexion!) becomes:
        //        Rx(rx)*(1,0,0) = (1,0,0), Ry(ry)*(1,0,0) = (cos(ry), 0, -sin(ry)) in MP space -> (cos(ry), 0, +sin(ry)) in entity space!
        //        Wait: when ry = 0 (arm forward), bone local +X is entity +X (horizontal!), so positive bend X bends forearm UPWARD/INWARD naturally!
        //        And if we also want axial roll so the bend plane matches poleDirYUp, we can compute subtle zRot if needed,
        //        or keep rz = 0 for clean singularity-free Minecraft arms!
        double rx = -Math.acos(clamp(mpY, -1.0, 1.0));
        double sinRx = Math.sin(rx);
        double ry = Math.abs(sinRx) > 1e-4 ? Math.atan2(-mpX, -mpZ) : 0.0;
        double rz = 0.0;

        // If poleDirYUp is provided, compute the minimal roll around the limb if pole significantly tilts the bend plane.
        if (poleDirYUp != null && poleDirYUp.lengthSqr() > 1e-6 && Math.abs(sinRx) > 0.15) {
            // Default elbow-bend plane normal in entity space is bone local +X = (cos(ry), 0, sin(ry))
            // Default outward bend direction (when elbow bends forward/up) is cross(boneX, unitDirYUp).
            Vec3 boneX = new Vec3(Math.cos(ry), 0.0, Math.sin(ry));
            Vec3 defaultPole = boneX.cross(unitDirYUp);
            Vec3 targetPole = perpendicularUnit(poleDirYUp, unitDirYUp, defaultPole);
            if (defaultPole.lengthSqr() > 1e-6 && targetPole.lengthSqr() > 1e-6) {
                Vec3 defN = defaultPole.normalize();
                double cosRoll = clamp(defN.dot(targetPole), -1.0, 1.0);
                double sinRoll = defN.cross(targetPole).dot(unitDirYUp);
                // Mild twist clamp (+/- 45 deg) so blocky Minecraft sleeves don't awkwardly invert.
                rz = clamp(Math.atan2(sinRoll, cosRoll), -Math.PI * 0.25, Math.PI * 0.25);
            }
        }

        return new Vec3(Math.toDegrees(rx), Math.toDegrees(ry), Math.toDegrees(rz));
    }

    /**
     * Inverse forward kinematics check matching {@link #limbDirectionToEulerDeg}:
     * returns the entity-local unit direction of a downward limb rotated by {@code eulerDeg}.
     */
    public static Vec3 eulerDegToLimbDirectionYUp(Vec3 eulerDeg) {
        double rx = Math.toRadians(eulerDeg.x);
        double ry = Math.toRadians(eulerDeg.y);
        double rz = Math.toRadians(eulerDeg.z);
        // Apply Rz(rz) * Ry(ry) * Rx(rx) to ModelPart rest vector (0, 1, 0):
        // Step 1: Rx(rx) * (0, 1, 0) = (0, cos(rx), sin(rx))
        double x1 = 0.0;
        double y1 = Math.cos(rx);
        double z1 = Math.sin(rx);
        // Step 2: Ry(ry) * (x1, y1, z1) = (x1*cos + z1*sin, y1, -x1*sin + z1*cos)
        double x2 = x1 * Math.cos(ry) + z1 * Math.sin(ry);
        double y2 = y1;
        double z2 = -x1 * Math.sin(ry) + z1 * Math.cos(ry);
        // Step 3: Rz(rz) * (x2, y2, z2) = (x2*cos - y2*sin, x2*sin + y2*cos, z2)
        double mpX = x2 * Math.cos(rz) - y2 * Math.sin(rz);
        double mpY = x2 * Math.sin(rz) + y2 * Math.cos(rz);
        double mpZ = z2;
        // Map ModelPart -> Entity-local: (+mpX, -mpY, -mpZ)
        return new Vec3(mpX, -mpY, -mpZ).normalize();
    }
}
