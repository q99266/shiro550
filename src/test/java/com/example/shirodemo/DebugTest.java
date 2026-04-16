package com.example.shirodemo;

import org.apache.shiro.codec.Base64;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;

/**
 * Shiro-550 反序列化调试测试类
 *
 * 用法：
 *   1. 在 IDEA 中 Debug 运行 main 方法
 *   2. 在关键行打断点
 *   3. 查看变量变化
 *
 * 断点建议：
 *   - 第 46 行：Base64解码后
 *   - 第 55 行：分离IV和密文
 *   - 第 67 行：AES解密后
 *   - 第 85 行：反序列化前
 */
public class DebugTest {

    // Shiro 1.2.4 默认密钥
    private static final String KEY_BASE64 = "kPH+bIxk5D2deZiIxcaaaA==";

    public static void main(String[] args) {
        System.out.println("========================================");
        System.out.println("Shiro-550 反序列化流程追踪调试");
        System.out.println("========================================\n");

        // 示例：请替换为你实际生成的 Cookie
        // 可以用 gen_payload.py 生成后，从文件读取
        String sampleCookie = readCookieFromFile();
        if (sampleCookie == null) {
            // 如果没有文件，使用示例（解密会失败）
            sampleCookie = "nSPffQGnnEra8wwtK92/O+aL+4fvsapifgcaGw/YbN...";
        }

        traceShiroDeserialization(sampleCookie);

        System.out.println("\n========================================");
        System.out.println("调试完成！");
        System.out.println("关键断点位置：");
        System.out.println("  1. Line 46: base64Decoded = Base64.decode(cookie)");
        System.out.println("  2. Line 55: System.arraycopy(base64Decoded...)");
        System.out.println("  3. Line 67: decryptedBytes = cipher.doFinal(encrypted)");
        System.out.println("  4. Line 85: Object obj = ois.readObject()");
        System.out.println("========================================");
    }

    /**
     * 追踪 Shiro 反序列化完整流程
     * @param cookieValue rememberMe Cookie 值
     */
    public static void traceShiroDeserialization(String cookieValue) {
        try {
            System.out.println("[STEP 1] 原始 Cookie:");
            System.out.println("  Base64: " + cookieValue.substring(0, Math.min(60, cookieValue.length())) + "...");
            System.out.println("  长度: " + cookieValue.length() + " 字符\n");

            // ========================================
            // Step 1: Base64 解码 (Shiro 代码)
            // org.apache.shiro.mgt.AbstractRememberMeManager.getRememberedSerializedIdentity()
            // ========================================
            System.out.println("[STEP 2] Base64 解码 (Shiro Base64.decode):");
            byte[] base64Decoded = Base64.decode(cookieValue);
            // 打断点：base64Decoded
            System.out.println("  解码后: " + base64Decoded.length + " 字节");
            System.out.println("  前16字节(IV): " + bytesToHex(base64Decoded, 16));
            System.out.println("  Java序列化魔数检查:");
            System.out.println("    第16-20字节(加密后的Magic): " + bytesToHex(base64Decoded, 20).substring(48));
            System.out.println("\n  [?] 注：前16字节是IV，后面是AES加密数据\n");

            // ========================================
            // Step 2: 分离 IV 和 密文 (Shiro 代码)
            // ========================================
            System.out.println("[STEP 3] 分离 IV 和 密文:");
            byte[] iv = new byte[16];
            byte[] encrypted = new byte[base64Decoded.length - 16];

            // 打断点分离过程
            breakpointSplitIV(base64Decoded, iv, encrypted); // 第55行

            System.out.println("  IV (16字节): " + bytesToHex(iv, 16));
            System.out.println("  密文 (" + encrypted.length + " 字节): " + bytesToHex(encrypted, 16) + "...\n");

            // ========================================
            // Step 3: AES-128-CBC 解密 (Shiro 代码)
            // org.apache.shiro.mgt.AbstractRememberMeManager.decrypt()
            // ========================================
            System.out.println("[STEP 4] AES-128-CBC 解密:");
            byte[] key = Base64.decode(KEY_BASE64);
            System.out.println("  密钥: " + KEY_BASE64);
            System.out.println("  密钥长度: " + key.length + " 字节 (AES-128)");
            System.out.println("  模式: AES/CBC/PKCS5Padding\n");

            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));

            // 打断点：解密前
            byte[] decryptedBytes = cipher.doFinal(encrypted); // 第67行

            System.out.println("  解密后: " + decryptedBytes.length + " 字节");
            System.out.println("  前4字节: " + bytesToHex(decryptedBytes, 4));

            // 验证 Java 序列化魔数
            if (decryptedBytes.length > 2 && decryptedBytes[0] == (byte) 0xAC && decryptedBytes[1] == (byte) 0xED) {
                System.out.println("  ✓ 是有效的 Java 序列化数据 (Magic: 0xAC ED)");
                System.out.println("  ✓ 版本号: " + String.format("%02X %02X", decryptedBytes[2], decryptedBytes[3]));
            } else {
                System.out.println("  ✗ 不是 Java 序列化数据！可能是:");
                System.out.println("    - 密钥错误");
                System.out.println("    - Padding 错误");
                System.out.println("    - 数据损坏");
                return;
            }

            // 分析序列化内容
            analyzeSerializedData(decryptedBytes);

            // ========================================
            // Step 4: 反序列化 (关键漏洞点！)
            // org.apache.shiro.mgt.AbstractRememberMeManager.deserialize()
            // ========================================
            System.out.println("\n[STEP 5] 反序列化 (漏洞触发点！):");
            System.out.println("  使用: ObjectInputStream.readObject()");
            System.out.println("  ⚠️ 没有过滤，直接反序列化！\n");

            // 打断点：反序列化前
            Object obj = doDeserialize(decryptedBytes); // 第85行

            // 如果执行到这里，说明反序列化"成功"（即已经触发了命令）
            // 实际上 calc.exe 已经弹出了！
            System.out.println("\n[STEP 6] 反序列化完成:");
            if (obj != null) {
                System.out.println("  对象类型: " + obj.getClass().getName());

                // 判断是正常登录还是恶意 payload
                if (obj instanceof PrincipalCollection) {
                    PrincipalCollection pc = (PrincipalCollection) obj;
                    System.out.println("  ✓ 这是正常的 PrincipalCollection (用户登录)");
                    System.out.println("  用户: " + pc.getPrimaryPrincipal());
                } else {
                    System.out.println("  ⚠️ 这是: " + obj.getClass().getName());
                    System.out.println("  ⚠️ 可能是恶意 payload！");
                }
            } else {
                System.out.println("  返回 null");
            }

        } catch (Exception e) {
            System.out.println("\n[ERROR] 异常: " + e.getClass().getName());
            System.out.println("消息: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * 分离 IV 和密文（用于打断点）
     */
    private static void breakpointSplitIV(byte[] src, byte[] iv, byte[] encrypted) {
        System.arraycopy(src, 0, iv, 0, 16);
        System.arraycopy(src, 16, encrypted, 0, src.length - 16);
    }

    /**
     * 反序列化（用于打断点）
     */
    private static Object doDeserialize(byte[] data) throws Exception {
        ByteArrayInputStream bais = new ByteArrayInputStream(data);
        ClassResolvingObjectInputStream ois = new ClassResolvingObjectInputStream(bais);
        try {
            return ois.readObject();
        } finally {
            ois.close();
        }
    }

    /**
     * 分析序列化数据内容
     */
    private static void analyzeSerializedData(byte[] data) {
        System.out.println("\n[分析] 序列化数据结构:");

        // TC_OBJECT = 0x73
        // TC_CLASSDESC = 0x72

        int pos = 0;
        while (pos < Math.min(100, data.length)) {
            int tc = data[pos] & 0xFF;
            String typeName = getTypeCodeName(tc);
            System.out.printf("  偏移 %3d: 0x%02X %s\n", pos, tc, typeName);

            // 跳过一些已知结构
            if (tc == 0x72) { // TC_CLASSDESC
                // 类名长度
                if (pos + 2 < data.length) {
                    int nameLen = ((data[pos + 1] & 0xFF) << 8) | (data[pos + 2] & 0xFF);
                    if (pos + 2 + nameLen <= data.length) {
                        String className = new String(data, pos + 3, nameLen);
                        System.out.println("           -> 类名: " + className);
                        pos += 3 + nameLen;
                        continue;
                    }
                }
            }

            pos++;
        }
    }

    private static String getTypeCodeName(int tc) {
        switch (tc) {
            case 0xAC: return "(Magic 1)";
            case 0xED: return "(Magic 2 - Java序列化)";
            case 0x00: return "TC_NULL";
            case 0x01: return "TC_REFERENCE";
            case 0x02: return "TC_CLASSDESC";
            case 0x03: return "TC_OBJECT";
            case 0x04: return "TC_STRING";
            case 0x05: return "TC_ARRAY";
            case 0x06: return "TC_CLASS";
            case 0x07: return "TC_BLOCKDATA";
            case 0x08: return "TC_ENDBLOCKDATA";
            case 0x09: return "TC_RESET";
            case 0x0A: return "TC_BLOCKDATALONG";
            case 0x0B: return "TC_EXCEPTION";
            case 0x0C: return "TC_LONGSTRING";
            case 0x0D: return "TC_PROXYCLASSDESC";
            case 0x0E: return "TC_ENUM";
            case 0x72: return "TC_CLASSDESC (0x72)";
            case 0x73: return "TC_OBJECT (0x73)";
            case 0x74: return "TC_STRING (0x74)";
            case 0x75: return "TC_ARRAY (0x75)";
            case 0x76: return "TC_CLASS (0x76)";
            case 0x77: return "TC_BLOCKDATA (0x77)";
            case 0x78: return "TC_ENDBLOCKDATA (0x78)";
            case 0x79: return "TC_RESET (0x79)";
            case 0x7A: return "TC_BLOCKDATALONG (0x7A)";
            case 0x7B: return "TC_EXCEPTION (0x7B)";
            case 0x7C: return "TC_LONGSTRING (0x7C)";
            case 0x7D: return "TC_PROXYCLASSDESC (0x7D)";
            case 0x7E: return "TC_ENUM (0x7E)";
            default: return "";
        }
    }

    private static String bytesToHex(byte[] bytes, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(len, bytes.length); i++) {
            sb.append(String.format("%02X ", bytes[i]));
        }
        return sb.toString();
    }

    /**
     * 从文件读取 Cookie（方便测试）
     */
    private static String readCookieFromFile() {
        try {
            File file = new File("payload_CommonsCollections6_calc.txt");
            if (file.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(file));
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("rememberMe=")) {
                        return line.substring(11);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * 自定义 ObjectInputStream（仿照 Shiro）
     */
    static class ClassResolvingObjectInputStream extends ObjectInputStream {
        public ClassResolvingObjectInputStream(InputStream in) throws IOException {
            super(in);
        }

        @Override
        protected Class<?> resolveClass(ObjectStreamClass desc) throws IOException, ClassNotFoundException {
            // 这里可以加断点，查看正在加载的类
            // 如果是恶意 payload，会加载 org.apache.commons.collections 等类
            return super.resolveClass(desc);
        }
    }
}
