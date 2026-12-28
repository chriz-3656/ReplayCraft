package org.replaycraft.core;

/** Classic easing functions used for camera path interpolation. */
public final class Easing {
    private Easing() {
    }

    public static double ease(String name, double t) {
        double x = Math.max(0.0, Math.min(1.0, t));
        if (name == null) {
            return x;
        }
        switch (name) {
            case "InQuad": return inQuad(x);
            case "OutQuad": return outQuad(x);
            case "InOutQuad": return inOutQuad(x);
            case "InCubic": return inCubic(x);
            case "OutCubic": return outCubic(x);
            case "InOutCubic": return inOutCubic(x);
            case "InQuart": return inQuart(x);
            case "OutQuart": return 1 - Math.pow(1 - x, 4);
            case "InOutQuart": return x < 0.5 ? 8 * Math.pow(x, 4) : 1 - Math.pow(-2 * x + 2, 4) / 2;
            case "InQuint": return Math.pow(x, 5);
            case "OutQuint": return 1 - Math.pow(1 - x, 5);
            case "InOutQuint": return x < 0.5 ? 16 * Math.pow(x, 5) : 1 - Math.pow(-2 * x + 2, 5) / 2;
            case "InSine": return 1 - Math.cos((x * Math.PI) / 2);
            case "OutSine": return Math.sin((x * Math.PI) / 2);
            case "InOutSine": return -(Math.cos(Math.PI * x) - 1) / 2;
            case "InExpo": return x == 0 ? 0 : Math.pow(2, 10 * x - 10);
            case "OutExpo": return x == 1 ? 1 : 1 - Math.pow(2, -10 * x);
            case "InOutExpo":
                if (x == 0) return 0;
                if (x == 1) return 1;
                return x < 0.5 ? Math.pow(2, 20 * x - 10) / 2 : (2 - Math.pow(2, -20 * x + 10)) / 2;
            case "InCirc": return 1 - Math.sqrt(1 - Math.pow(x, 2));
            case "OutCirc": return Math.sqrt(1 - Math.pow(x - 1, 2));
            case "InOutCirc":
                return x < 0.5
                        ? (1 - Math.sqrt(1 - Math.pow(2 * x, 2))) / 2
                        : (Math.sqrt(1 - Math.pow(-2 * x + 2, 2)) + 1) / 2;
            case "InBack": return c3(x, 1.70158);
            case "OutBack": return outBack(x, 1.70158);
            case "InOutBack": return inOutBack(x, 1.70158 * 1.525);
            case "InBounce": return 1 - outBounce(1 - x);
            case "OutBounce": return outBounce(x);
            case "InOutBounce":
                return x < 0.5 ? (1 - outBounce(1 - 2 * x)) / 2 : (1 + outBounce(2 * x - 1)) / 2;
            case "InElastic": return inElastic(x);
            case "OutElastic": return outElastic(x);
            case "InOutElastic": return inOutElastic(x);
            case "Spring":
                return outElastic(x);
            case "Linear":
            default:
                return x;
        }
    }

    private static double inQuad(double x) {
        return x * x;
    }

    private static double outQuad(double x) {
        return 1 - (1 - x) * (1 - x);
    }

    private static double inOutQuad(double x) {
        return x < 0.5 ? 2 * x * x : 1 - Math.pow(-2 * x + 2, 2) / 2;
    }

    private static double inCubic(double x) {
        return x * x * x;
    }

    private static double outCubic(double x) {
        return 1 - Math.pow(1 - x, 3);
    }

    private static double inOutCubic(double x) {
        return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
    }

    private static double inQuart(double x) {
        return x * x * x * x;
    }

    private static double c3(double x, double s) {
        return (s + 1) * x * x * x - s * x * x;
    }

    private static double outBack(double x, double s) {
        double f = x - 1;
        return 1 + (s + 1) * f * f * f + s * f * f;
    }

    private static double inOutBack(double x, double s) {
        if (x < 0.5) {
            return (Math.pow(2 * x, 2) * ((s + 1) * 2 * x - s)) / 2;
        }
        return (Math.pow(2 * x - 2, 2) * ((s + 1) * (x * 2 - 2) + s) + 2) / 2;
    }

    private static double outBounce(double x) {
        double n1 = 7.5625;
        double d1 = 2.75;
        if (x < 1 / d1) {
            return n1 * x * x;
        }
        if (x < 2 / d1) {
            x -= 1.5 / d1;
            return n1 * x * x + 0.75;
        }
        if (x < 2.5 / d1) {
            x -= 2.25 / d1;
            return n1 * x * x + 0.9375;
        }
        x -= 2.625 / d1;
        return n1 * x * x + 0.984375;
    }

    private static double inElastic(double x) {
        if (x == 0) return 0;
        if (x == 1) return 1;
        return -Math.pow(2, 10 * x - 10) * Math.sin((x * 10 - 10.75) * ((2 * Math.PI) / 3));
    }

    private static double outElastic(double x) {
        if (x == 0) return 0;
        if (x == 1) return 1;
        return Math.pow(2, -10 * x) * Math.sin((x * 10 - 0.75) * ((2 * Math.PI) / 3)) + 1;
    }

    private static double inOutElastic(double x) {
        if (x == 0) return 0;
        if (x == 1) return 1;
        double c5 = (2 * Math.PI) / 4.5;
        if (x < 0.5) {
            return -(Math.pow(2, 20 * x - 10) * Math.sin((20 * x - 11.125) * c5)) / 2;
        }
        return (Math.pow(2, -20 * x + 10) * Math.sin((20 * x - 11.125) * c5)) / 2 + 1;
    }
}
