// Brings the newest translations into the app before a release, so the languages the app is built with start from them. Run it with the folder of the translations, else it reads their newest release.
const fs = require("fs");
const path = require("path");

const from = process.argv[2] || "https://github.com/Sumizuri/translations/releases/latest/download";
const resources = path.join(__dirname, "..", "app", "shared", "src", "commonMain", "composeResources");

const escape = (text) =>
  text.replace(/\\/g, "\\\\").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/\n/g, "\\n").replace(/\t/g, "\\t");
const unescape = (text) =>
  text
    .replace(/&(amp|lt|gt|quot|apos);/g, (_, name) => ({ amp: "&", lt: "<", gt: ">", quot: '"', apos: "'" })[name])
    .replace(/\\([nt\\])/g, (_, mark) => ({ n: "\n", t: "\t", "\\": "\\" })[mark]);

async function read(code) {
  if (!/^https?:/.test(from)) return JSON.parse(fs.readFileSync(path.join(from, "languages", `${code}.json`), "utf8"));
  const answer = await fetch(`${from}/${code}.json`);
  if (!answer.ok) throw new Error(`${code} answered ${answer.status}`);
  return answer.json();
}

(async () => {
  // Only the lines the English still has are taken.
  const english = fs.readFileSync(path.join(resources, "values", "strings.xml"), "utf8");
  const known = new Set([...english.matchAll(/<(?:string|plurals) name="([^"]+)"/g)].map((found) => found[1]));
  for (const folder of fs.readdirSync(resources).filter((name) => /^values-[a-z]{2,3}(-r[A-Z]{2})?$/.test(name))) {
    const code = folder.slice("values-".length).replace("-r", "-");
    const { words } = await read(code);
    const file = path.join(resources, folder, "strings.xml");
    const whole = fs.readFileSync(file, "utf8");
    const end = whole.includes("\r\n") ? "\r\n" : "\n";
    const here = new Set();
    let changed = 0;
    const one = (text, next) => {
      if (typeof next !== "string" || unescape(text) === next) return text;
      changed++;
      return escape(next);
    };
    let out = whole.replace(/(<string name="([^"]+)"[^>]*>)([\s\S]*?)(<\/string>)/g, (_, open, key, text, close) => {
      here.add(key);
      return open + one(text, words[key]) + close;
    });
    out = out.replace(/<plurals name="([^"]+)"[^>]*>[\s\S]*?<\/plurals>/g, (block, key) => {
      here.add(key);
      return block.replace(/(<item quantity="(\w+)"[^>]*>)([\s\S]*?)(<\/item>)/g, (_, open, form, text, close) => open + one(text, words[key]?.[form]) + close);
    });
    const added = Object.keys(words).filter((key) => known.has(key) && !here.has(key));
    const lines = added.flatMap((key) =>
      typeof words[key] === "string"
        ? [`    <string name="${key}">${escape(words[key])}</string>`]
        : [
            `    <plurals name="${key}">`,
            ...Object.entries(words[key]).map(([form, text]) => `        <item quantity="${form}">${escape(text)}</item>`),
            "    </plurals>",
          ],
    );
    if (lines.length) out = out.replace(/<\/resources>/, () => [...lines, "</resources>"].join(end));
    if (out !== whole) fs.writeFileSync(file, out);
    console.log(`${code}: ${changed} changed, ${added.length} new`);
  }
})();
