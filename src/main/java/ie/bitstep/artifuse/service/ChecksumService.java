package ie.bitstep.artifuse.service;

import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
public class ChecksumService {

    private static final String EXT_SHA1   = ".sha1";
    private static final String EXT_MD5    = ".md5";
    private static final String EXT_SHA256 = ".sha256";
    private static final String EXT_SHA512 = ".sha512";

    public boolean isChecksumPath(String path) {
        return path.endsWith(EXT_SHA1)
                || path.endsWith(EXT_MD5)
                || path.endsWith(EXT_SHA256)
                || path.endsWith(EXT_SHA512);
    }

    public String stripExtension(String path) {
        if (path.endsWith(EXT_SHA512)) return path.substring(0, path.length() - EXT_SHA512.length());
        if (path.endsWith(EXT_SHA256)) return path.substring(0, path.length() - EXT_SHA256.length());
        if (path.endsWith(EXT_SHA1))   return path.substring(0, path.length() - EXT_SHA1.length());
        if (path.endsWith(EXT_MD5))    return path.substring(0, path.length() - EXT_MD5.length());
        return path;
    }

    /** Returns the JCA algorithm name for the checksum extension on the given path. */
    public String algorithm(String path) {
        if (path.endsWith(EXT_SHA512)) return "SHA-512";
        if (path.endsWith(EXT_SHA256)) return "SHA-256";
        if (path.endsWith(EXT_SHA1))   return "SHA-1";
        if (path.endsWith(EXT_MD5))    return "MD5";
        throw new IllegalArgumentException("Not a checksum path: " + path);
    }

    /** Computes a lowercase hex digest. No trailing newline. */
    public String hex(byte[] bytes, String algorithm) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Checksum algorithm not available: " + algorithm, e);
        }
    }
}
