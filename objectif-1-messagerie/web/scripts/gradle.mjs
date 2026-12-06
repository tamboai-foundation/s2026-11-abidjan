// Lance le wrapper Gradle du dossier core/ adapté au système :
// gradlew.bat sous Windows, ./gradlew sous Linux/macOS.
// Usage : node scripts/gradle.mjs <tâches et options Gradle>
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import path from "node:path";

const coreDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..", "core");
const isWindows = process.platform === "win32";
const wrapper = isWindows ? "gradlew.bat" : "./gradlew";

// Sous Windows, un .bat doit passer par le shell (cmd.exe).
const child = spawn(wrapper, process.argv.slice(2), {
  cwd: coreDir,
  stdio: "inherit",
  shell: isWindows,
});

child.on("error", (err) => {
  console.error(`Impossible de lancer ${wrapper} dans ${coreDir} : ${err.message}`);
  process.exit(1);
});

child.on("exit", (code, signal) => {
  if (signal) process.kill(process.pid, signal);
  process.exit(code ?? 1);
});
