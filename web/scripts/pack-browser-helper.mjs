// The Browser Helper as the zip that web.arvio.tv offers and the stores take.
// A plain, uncompressed zip with fixed dates: the same files give the same bytes.
import { createHash } from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { crc32 } from "node:zlib";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
export const SOURCE = path.join(root, "browser-extension");
export const TARGET = path.join(root, "web/public/downloads/arvio-browser-helper.zip");
const FILES = ["manifest.json", "background.js", "bridge.html", "bridge.js", "announce.js", "icons/16.png", "icons/32.png", "icons/48.png", "icons/128.png"];

export function pack() {
  const parts = [];
  const directory = [];
  let offset = 0;
  for (const name of FILES) {
    const data = fs.readFileSync(path.join(SOURCE, name));
    const fields = Buffer.alloc(26);
    fields.writeUInt16LE(20, 0);
    fields.writeUInt16LE(0x21, 8); // 1 January 1980
    fields.writeUInt32LE(crc32(data), 10);
    fields.writeUInt32LE(data.length, 14);
    fields.writeUInt32LE(data.length, 18);
    fields.writeUInt16LE(name.length, 22);
    parts.push(Buffer.from("PK\x03\x04", "latin1"), fields, Buffer.from(name), data);
    const tail = Buffer.alloc(14);
    tail.writeUInt32LE(offset, 10);
    directory.push(Buffer.from("PK\x01\x02\x14\x00", "latin1"), fields, tail, Buffer.from(name));
    offset += 30 + name.length + data.length;
  }
  const index = Buffer.concat(directory);
  const end = Buffer.alloc(22);
  end.write("PK\x05\x06", "latin1");
  end.writeUInt16LE(FILES.length, 8);
  end.writeUInt16LE(FILES.length, 10);
  end.writeUInt32LE(index.length, 12);
  end.writeUInt32LE(offset, 16);
  return Buffer.concat([...parts, index, end]);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const zip = pack();
  fs.mkdirSync(path.dirname(TARGET), { recursive: true });
  fs.writeFileSync(TARGET, zip);
  console.log(`${path.relative(root, TARGET)} ${zip.length} bytes ${createHash("sha256").update(zip).digest("hex").slice(0, 12)}`);
}
