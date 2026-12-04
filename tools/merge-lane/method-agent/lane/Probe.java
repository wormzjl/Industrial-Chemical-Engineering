package lane;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Puts a call to {@link Hits#hit(int)} at the start of every method that has code: ldc_w id, invokestatic, nop, nop.
 * The 8 bytes are a multiple of 4, so tableswitch and lookupswitch keep their padding. Branch offsets are relative and
 * stay as they are; the absolute offsets move by 8: the exception table, the first StackMapTable delta and every
 * Uninitialized entry, the line number and local variable tables. Type annotations on code are dropped.
 */
final class Probe {
    private static final int SHIFT = 8;
    private static final String HITS = "lane/Hits";

    private Probe() {
    }

    private record Method(int start, int end, String name, String desc, int codeAt, boolean hasCode) {
    }

    /** The instrumented class, or null to keep it as it is. Registers each method's id with {@link Hits}. */
    static byte[] instrument(byte[] b, String className) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(b);
        if (in.getInt() != 0xCAFEBABE) return null;
        in.getInt(); // minor, major
        int cpCount = in.getShort() & 0xFFFF;
        String[] utf = new String[cpCount];
        int cpStart = in.position();
        for (int i = 1; i < cpCount; i++) {
            int tag = in.get() & 0xFF;
            switch (tag) {
                case 1 -> {
                    int len = in.getShort() & 0xFFFF;
                    utf[i] = new DataInputStream(new ByteArrayInputStream(b, in.position() - 2, len + 2)).readUTF();
                    in.position(in.position() + len);
                }
                case 7, 8, 16, 19, 20 -> in.position(in.position() + 2);
                case 15 -> in.position(in.position() + 3);
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.position(in.position() + 4);
                case 5, 6 -> {
                    in.position(in.position() + 8);
                    i++;
                }
                default -> throw new IOException("constant tag " + tag);
            }
        }
        int cpEnd = in.position();
        in.position(in.position() + 6); // access, this, super
        int interfaces = in.getShort() & 0xFFFF;
        in.position(in.position() + 2 * interfaces);
        for (int f = in.getShort() & 0xFFFF; f > 0; f--) skipMember(in);
        int methodsAt = in.position();
        int methodCount = in.getShort() & 0xFFFF;
        List<Method> methods = new ArrayList<>();
        for (int m = 0; m < methodCount; m++) {
            int start = in.position();
            in.getShort();
            String name = utf[in.getShort() & 0xFFFF], desc = utf[in.getShort() & 0xFFFF];
            int codeAt = -1;
            boolean hasCode = false;
            for (int a = in.getShort() & 0xFFFF; a > 0; a--) {
                int at = in.position();
                String attr = utf[in.getShort() & 0xFFFF];
                int len = in.getInt();
                // A method of more than 65 527 bytes of code has no room for the probe: it counts as run in every window.
                if (attr.equals("Code")) {
                    hasCode = true;
                    if (in.getInt(at + 10) + SHIFT <= 65535) codeAt = at;
                }
                in.position(in.position() + len);
            }
            methods.add(new Method(start, in.position(), name, desc, codeAt, hasCode));
        }
        int methodsEnd = in.position();
        int probed = (int) methods.stream().filter(m -> m.codeAt >= 0).count();
        if (cpCount + 6 + probed > 65535) throw new IOException("no room in the constant pool");
        // The ids are taken only when the class is sure to be instrumented: an id that no probe carries would never hit.
        int[] ids = new int[methods.size()];
        for (int m = 0; m < methods.size(); m++) {
            Method method = methods.get(m);
            if (method.hasCode) ids[m] = Hits.register(className + "." + method.name + method.desc, method.codeAt >= 0);
        }
        if (probed == 0) return null;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(b.length + 64 + 16 * probed);
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(b, 0, 8);
        out.writeShort(cpCount + 6 + probed);
        out.write(b, cpStart, cpEnd - cpStart);
        int hitsName = cpCount, hitsClass = cpCount + 1, hitName = cpCount + 2, hitDesc = cpCount + 3,
                nameAndType = cpCount + 4, methodRef = cpCount + 5;
        out.writeByte(1);
        out.writeUTF(HITS);
        out.writeByte(7);
        out.writeShort(hitsName);
        out.writeByte(1);
        out.writeUTF("hit");
        out.writeByte(1);
        out.writeUTF("(I)V");
        out.writeByte(12);
        out.writeShort(hitName);
        out.writeShort(hitDesc);
        out.writeByte(10);
        out.writeShort(hitsClass);
        out.writeShort(nameAndType);
        int[] constant = new int[methods.size()];
        int next = cpCount + 6;
        for (int m = 0; m < methods.size(); m++) {
            if (methods.get(m).codeAt < 0) continue;
            constant[m] = next++;
            out.writeByte(3);
            out.writeInt(ids[m]);
        }
        out.write(b, cpEnd, methodsAt - cpEnd);
        out.writeShort(methodCount);
        for (int m = 0; m < methods.size(); m++) {
            Method method = methods.get(m);
            if (method.codeAt < 0) {
                out.write(b, method.start, method.end - method.start);
                continue;
            }
            out.write(b, method.start, method.codeAt - method.start);
            int attributeLength = ByteBuffer.wrap(b).getInt(method.codeAt + 2);
            writeCode(b, method.codeAt, utf, constant[m], methodRef, out);
            int after = method.codeAt + 6 + attributeLength;
            out.write(b, after, method.end - after);
        }
        out.write(b, methodsEnd, b.length - methodsEnd);
        out.flush();
        return bytes.toByteArray();
    }

    private static void skipMember(ByteBuffer in) {
        in.position(in.position() + 6);
        for (int a = in.getShort() & 0xFFFF; a > 0; a--) {
            in.getShort();
            int len = in.getInt();
            in.position(in.position() + len);
        }
    }

    private static void writeCode(byte[] b, int at, String[] utf, int idConstant, int methodRef, DataOutputStream out) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(b);
        in.position(at);
        int nameIndex = in.getShort() & 0xFFFF;
        in.getInt();
        int maxStack = in.getShort() & 0xFFFF, maxLocals = in.getShort() & 0xFFFF, codeLength = in.getInt();
        ByteArrayOutputStream bodyBytes = new ByteArrayOutputStream();
        DataOutputStream body = new DataOutputStream(bodyBytes);
        body.writeShort(Math.max(maxStack, 1));
        body.writeShort(maxLocals);
        body.writeInt(codeLength + SHIFT);
        body.writeByte(0x13); // ldc_w
        body.writeShort(idConstant);
        body.writeByte(0xB8); // invokestatic
        body.writeShort(methodRef);
        body.writeByte(0);
        body.writeByte(0);
        body.write(b, in.position(), codeLength);
        in.position(in.position() + codeLength);
        int handlers = in.getShort() & 0xFFFF;
        body.writeShort(handlers);
        for (int h = 0; h < handlers; h++) {
            body.writeShort((in.getShort() & 0xFFFF) + SHIFT);
            body.writeShort((in.getShort() & 0xFFFF) + SHIFT);
            body.writeShort((in.getShort() & 0xFFFF) + SHIFT);
            body.writeShort(in.getShort() & 0xFFFF);
        }
        int attributes = in.getShort() & 0xFFFF;
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        DataOutputStream keep = new DataOutputStream(kept);
        int keptCount = 0;
        for (int a = 0; a < attributes; a++) {
            int attrName = in.getShort() & 0xFFFF;
            int len = in.getInt();
            int start = in.position();
            String name = utf[attrName];
            byte[] data = switch (name) {
                case "StackMapTable" -> stackMap(b, start);
                case "LineNumberTable" -> shiftTable(b, start, 4, 0);
                case "LocalVariableTable", "LocalVariableTypeTable" -> shiftTable(b, start, 10, 0);
                default -> name.endsWith("TypeAnnotations") ? null : java.util.Arrays.copyOfRange(b, start, start + len);
            };
            in.position(start + len);
            if (data == null) continue;
            keep.writeShort(attrName);
            keep.writeInt(data.length);
            keep.write(data);
            keptCount++;
        }
        body.writeShort(keptCount);
        body.write(kept.toByteArray());
        body.flush();
        out.writeShort(nameIndex);
        out.writeInt(bodyBytes.size());
        bodyBytes.writeTo(out);
    }

    /** A table of entries of {@code size} bytes after a u2 count, each starting with a u2 pc at {@code pcAt}. */
    private static byte[] shiftTable(byte[] b, int start, int size, int pcAt) {
        int n = ((b[start] & 0xFF) << 8) | (b[start + 1] & 0xFF);
        byte[] data = java.util.Arrays.copyOfRange(b, start, start + 2 + n * size);
        ByteBuffer t = ByteBuffer.wrap(data);
        for (int i = 0; i < n; i++) {
            int p = 2 + i * size + pcAt;
            t.putShort(p, (short) ((t.getShort(p) & 0xFFFF) + SHIFT));
        }
        return data;
    }

    private static byte[] stackMap(byte[] b, int start) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(b);
        in.position(start);
        int frames = in.getShort() & 0xFFFF;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(frames);
        for (int f = 0; f < frames; f++) {
            int type = in.get() & 0xFF;
            int add = f == 0 ? SHIFT : 0;
            if (type < 64) {
                int delta = type + add;
                if (delta < 64) out.writeByte(delta);
                else {
                    out.writeByte(251);
                    out.writeShort(delta);
                }
            } else if (type < 128) {
                int delta = type - 64 + add;
                if (delta < 64) out.writeByte(64 + delta);
                else {
                    out.writeByte(247);
                    out.writeShort(delta);
                }
                verification(in, out);
            } else if (type < 247) {
                throw new IOException("frame type " + type);
            } else {
                out.writeByte(type);
                out.writeShort((in.getShort() & 0xFFFF) + add);
                if (type == 247) verification(in, out);
                else if (type >= 252 && type <= 254) for (int k = type - 251; k > 0; k--) verification(in, out);
                else if (type == 255) {
                    int locals = in.getShort() & 0xFFFF;
                    out.writeShort(locals);
                    for (int k = 0; k < locals; k++) verification(in, out);
                    int stack = in.getShort() & 0xFFFF;
                    out.writeShort(stack);
                    for (int k = 0; k < stack; k++) verification(in, out);
                }
            }
        }
        out.flush();
        return bytes.toByteArray();
    }

    private static void verification(ByteBuffer in, DataOutputStream out) throws IOException {
        int tag = in.get() & 0xFF;
        out.writeByte(tag);
        if (tag == 7) out.writeShort(in.getShort() & 0xFFFF);
        else if (tag == 8) out.writeShort((in.getShort() & 0xFFFF) + SHIFT); // Uninitialized: the pc of its new
    }
}
