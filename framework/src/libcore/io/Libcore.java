package libcore.io;

public final class Libcore {
    private Libcore() {}
    public static final Os os = n -> switch (n) {
        case 1 -> "Operation not permitted";
        case 2 -> "No such file or directory";
        case 9 -> "Bad file descriptor";
        case 13 -> "Permission denied";
        case 17 -> "File exists";
        case 22 -> "Invalid argument";
        case 38 -> "Function not implemented";
        default -> "Error " + n;
    };
}
