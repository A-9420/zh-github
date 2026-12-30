package com.macang.keyvault;

import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯 Java 的 APK Signature Scheme v2 签名器。
 * 不依赖 apksigner / 外部二进制，全部在进程内完成。
 * 兼容 Android 7.0+（minSdk 24 起 v2 即被系统识别）。
 */
public final class ApkSigner {

    static final byte[] MAGIC = "APK Sig Block 42".getBytes();
    static final int    ID_V2 = 0x7109871a;
    static final int    ALG_RSA_SHA256 = 0x0103;
    static final int    CHUNK = 1024 * 1024;
    static final int    EOCD_SIG = 0x06054b50;

    private ApkSigner() {}

    /**
     * 对 APK 字节流做 v2 签名。
     * 会自动剥离已存在的 APK Signing Block（重签场景），不影响 ZIP 内条目偏移。
     */
    public static byte[] sign(byte[] apk, PrivateKey key, X509Certificate cert) throws Exception {
        int eocdStart = findEocd(apk);
        if (eocdStart < 0) throw new IllegalArgumentException("找不到 EOCD，不是有效的 APK 文件");

        int cdSize   = readIntLE(apk, eocdStart + 12);
        int cdOffset = readIntLE(apk, eocdStart + 16);
        if (cdOffset < 0 || cdSize < 0 || (long) cdOffset + cdSize > apk.length) {
            throw new IllegalArgumentException("EOCD 里的目录偏移越界");
        }

        // 已有签名块 → 先剥掉，否则会出现两个签名块
        int oldBlockStart = findBlockStart(apk, cdOffset);
        int contentEnd = oldBlockStart >= 0 ? oldBlockStart : cdOffset;

        // v3.8.5：已有 v1 签名（META-INF/*.SF|*.RSA|*.DSA|*.EC|MANIFEST.MF）→ 覆盖重签时一并剔除
        byte[] cd = filterCentralDir(apk, cdOffset, cdSize);
        int entries = countCentralDir(cd);
        int newCdSize = cd.length;

        // base = 条目内容区 + 中央目录（已剔旧签名条目）
        byte[] base = new byte[contentEnd + newCdSize];
        System.arraycopy(apk, 0, base, 0, contentEnd);
        System.arraycopy(cd, 0, base, contentEnd, newCdSize);
        int baseCdStart = contentEnd;

        byte[] oldEocd = new byte[apk.length - eocdStart];
        System.arraycopy(apk, eocdStart, oldEocd, 0, oldEocd.length);

        // 签名块长度与摘要内容无关（摘要定长），先占位算长度
        byte[] placeholder = buildBlock(new byte[32], key, cert);

        // 摘要用的 EOCD：条目数 / 目录长度改为剔除后的值，cdOffset 指向签名块起点
        byte[] digestEocd = patchEocd(oldEocd, entries, newCdSize, baseCdStart);
        byte[] digest = computeDigest(base, baseCdStart, newCdSize, digestEocd);

        byte[] block = buildBlock(digest, key, cert);
        if (block.length != placeholder.length) {
            throw new IllegalStateException("签名块长度不稳定，拒绝产出");
        }

        // 写入文件的 EOCD：cdOffset 加上签名块长度
        byte[] newEocd = patchEocd(oldEocd, entries, newCdSize, baseCdStart + block.length);

        byte[] out = new byte[baseCdStart + block.length + newCdSize + newEocd.length];
        int p = 0;
        System.arraycopy(base, 0, out, p, baseCdStart); p += baseCdStart;
        System.arraycopy(block, 0, out, p, block.length); p += block.length;
        System.arraycopy(base, baseCdStart, out, p, newCdSize); p += newCdSize;
        System.arraycopy(newEocd, 0, out, p, newEocd.length);
        return out;
    }

    /** 覆盖重签：剔掉 META-INF 下旧签名条目，其余条目原样保留（数据区不动，offset 不变） */
    static byte[] filterCentralDir(byte[] apk, int cdOffset, int cdSize) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int p = cdOffset, end = cdOffset + cdSize;
        while (p + 46 <= end && readIntLE(apk, p) == 0x02014b50) {
            int nameLen  = readShortLE(apk, p + 28);
            int extraLen = readShortLE(apk, p + 30);
            int cmtLen   = readShortLE(apk, p + 32);
            int rec = 46 + nameLen + extraLen + cmtLen;
            if (p + rec > end) break;
            String name = new String(apk, p + 46, nameLen, java.nio.charset.StandardCharsets.UTF_8);
            if (!isSigEntry(name)) out.write(apk, p, rec);
            p += rec;
        }
        return out.toByteArray();
    }

    static int countCentralDir(byte[] cd) {
        int p = 0, n = 0;
        while (p + 46 <= cd.length && readIntLE(cd, p) == 0x02014b50) {
            p += 46 + readShortLE(cd, p + 28) + readShortLE(cd, p + 30) + readShortLE(cd, p + 32);
            n++;
        }
        return n;
    }

    /** 是否是 v1 签名相关条目 */
    static boolean isSigEntry(String name) {
        String u = name.toUpperCase(java.util.Locale.US);
        if (!u.startsWith("META-INF/")) return false;
        String f = u.substring(u.lastIndexOf('/') + 1);
        return f.endsWith(".MF") || f.endsWith(".SF") || f.endsWith(".RSA")
                || f.endsWith(".DSA") || f.endsWith(".EC");
    }

    static byte[] patchEocd(byte[] eocd, int entries, int cdSize, int cdOffset) {
        byte[] b = eocd.clone();
        putShortLE(b, 8, entries);
        putShortLE(b, 10, entries);
        putIntLE(b, 12, cdSize);
        putIntLE(b, 16, cdOffset);
        return b;
    }

    /** 描述原包已有的签名，例如 "v1+v2" / "无" */
    public static String existingSignature(byte[] apk) {
        StringBuilder sb = new StringBuilder();
        try {
            int eocd = findEocd(apk);
            if (eocd < 0) return "无法识别";
            int cdSize = readIntLE(apk, eocd + 12), cdOffset = readIntLE(apk, eocd + 16);
            int p = cdOffset, end = cdOffset + cdSize;
            boolean v1 = false;
            while (p + 46 <= end && readIntLE(apk, p) == 0x02014b50) {
                int nl = readShortLE(apk, p + 28), el = readShortLE(apk, p + 30), cl = readShortLE(apk, p + 32);
                if (isSigEntry(new String(apk, p + 46, nl, java.nio.charset.StandardCharsets.UTF_8))) v1 = true;
                p += 46 + nl + el + cl;
            }
            boolean v2 = false, v3 = false;
            int bs = findBlockStart(apk, cdOffset);
            if (bs >= 0) {
                int q = bs + 8;                       // 跳过起始 uint64
                int blockEnd = cdOffset - 16;         // MAGIC(16) 前是结束 uint64
                while (q + 12 <= blockEnd) {
                    long len = readLongLE(apk, q);
                    if (len < 4 || q + 8 + len > blockEnd) break;
                    int id = readIntLE(apk, q + 8);
                    if (id == 0x7109871a) v2 = true;
                    if (id == 0xf05368c0) v3 = true;
                    q += 8 + (int) len;
                }
            }
            if (v1) sb.append("v1");
            if (v2) sb.append(sb.length() > 0 ? "+v2" : "v2");
            if (v3) sb.append(sb.length() > 0 ? "+v3" : "v3");
        } catch (Throwable t) { return "无法识别"; }
        return sb.length() == 0 ? "无" : sb.toString();
    }

    // ---------------- 摘要 ----------------

    static byte[] computeDigest(byte[] base, int cdStart, int cdSize, byte[] eocd) throws Exception {
        List<byte[]> chunks = new ArrayList<byte[]>();
        chunkInto(base, 0, cdStart, chunks);          // 1) 条目内容
        chunkInto(base, cdStart, cdSize, chunks);     // 2) 中央目录
        chunkInto(eocd, 0, eocd.length, chunks);      // 3) EOCD（已改 cdOffset）
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update((byte) 0x5a);
        md.update(uint32(chunks.size()));
        for (byte[] c : chunks) md.update(c);
        return md.digest();
    }

    static void chunkInto(byte[] data, int off, int len, List<byte[]> acc) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        int p = 0;
        while (p < len) {
            int n = Math.min(CHUNK, len - p);
            md.reset();
            md.update((byte) 0xa5);
            md.update(uint32(n));
            md.update(data, off + p, n);
            acc.add(md.digest());
            p += n;
        }
    }

    // ---------------- 签名块构造 ----------------

    static byte[] buildBlock(byte[] digest, PrivateKey key, X509Certificate cert) throws Exception {
        // signed data = lp(digests) + lp(certificates) + lp(attrs)
        // digests   = lp( sequence of lp( algId + lp(digest) ) )
        byte[] digestEntry = lp(cat(uint32(ALG_RSA_SHA256), lp(digest)));
        byte[] signedDataContent = cat(
                lp(digestEntry),
                lp(lp(cert.getEncoded())),
                lp(new byte[0]));
        byte[] signedData = lp(signedDataContent);

        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(key);
        s.update(signedDataContent);   // 签的是内容本体，不含长度前缀
        byte[] sigBytes = s.sign();

        // signatures = lp( sequence of lp( algId + lp(signature) ) )
        byte[] sigEntry = lp(cat(uint32(ALG_RSA_SHA256), lp(sigBytes)));
        byte[] signatures = lp(sigEntry);
        byte[] pubKey = lp(cert.getPublicKey().getEncoded());

        byte[] signer = lp(cat(signedData, signatures, pubKey));
        byte[] value = lp(signer);

        int pairLen = 4 + value.length;
        byte[] pairs = cat(uint64(pairLen), uint32(ID_V2), value);
        int blockSize = pairs.length + 8 + 16;
        return cat(uint64(blockSize), pairs, uint64(blockSize), MAGIC);
    }

    // ---------------- 定位 ----------------

    static int findEocd(byte[] b) {
        int min = Math.max(0, b.length - 65557);
        for (int i = b.length - 22; i >= min; i--) {
            if (readIntLE(b, i) == EOCD_SIG) {
                int commentLen = (b[i + 20] & 0xFF) | ((b[i + 21] & 0xFF) << 8);
                if (i + 22 + commentLen == b.length) return i;
            }
        }
        return -1;
    }

    static int findBlockStart(byte[] b, int cdOffset) {
        int mi = lastIndexOf(b, MAGIC, cdOffset);
        if (mi < 8) return -1;
        long V = readLongLE(b, mi - 8);
        if (V <= 24 || V > b.length) return -1;
        long s = mi - V + 8;
        if (s < 0 || s >= cdOffset) return -1;
        if (readLongLE(b, (int) s) != V) return -1;
        return (int) s;
    }

    static int lastIndexOf(byte[] hay, byte[] needle, int limit) {
        int start = Math.min(hay.length - needle.length, limit - needle.length);
        outer:
        for (int i = start; i >= 0; i--) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    // ---------------- 编解码工具 ----------------

    static byte[] cat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        int o = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, o, p.length);
            o += p.length;
        }
        return out;
    }

    /** uint32 小端长度前缀 */
    static byte[] lp(byte[] data) {
        return cat(uint32(data.length), data);
    }

    static byte[] uint32(int v) {
        return new byte[]{(byte) v, (byte) (v >>> 8), (byte) (v >>> 16), (byte) (v >>> 24)};
    }

    static byte[] uint64(long v) {
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (v >>> (8 * i));
        return b;
    }

    static int readIntLE(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    static long readLongLE(byte[] b, int off) {
        long v = 0;
        for (int i = 7; i >= 0; i--) v = (v << 8) | (b[off + i] & 0xFFL);
        return v;
    }

    static int readShortLE(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    static void putShortLE(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >>> 8);
    }

    static void putIntLE(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >>> 8);
        b[off + 2] = (byte) (v >>> 16);
        b[off + 3] = (byte) (v >>> 24);
    }
}
