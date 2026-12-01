import { cp, mkdir, readdir, rm } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const consoleRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const generatedRoot = path.join(consoleRoot, "dist", "public");
const staticRoot = path.resolve(consoleRoot, "..", "src", "main", "resources", "static");
const assetRoot = path.join(staticRoot, "assets");

await mkdir(assetRoot, { recursive: true });
await rm(path.join(staticRoot, "__manus__"), { recursive: true, force: true });
await rm(path.join(staticRoot, ".gitkeep"), { force: true });
for (const name of await readdir(assetRoot)) {
  if (/^index-.*\.(?:js|css)$/.test(name)) {
    await rm(path.join(assetRoot, name));
  }
}
await cp(generatedRoot, staticRoot, { recursive: true, force: true });
console.log(`Integrated the frontend from ${path.relative(consoleRoot, generatedRoot)} into Spring Boot static resources.`);
