import fs from "node:fs/promises";
import path from "node:path";

const root = path.resolve(import.meta.dirname, "..");
const listingsPath = path.join(root, "playstore", "listings.json");
const data = JSON.parse(await fs.readFile(listingsPath, "utf8"));
const limits = { title: 30, shortDescription: 80, fullDescription: 4000, releaseNotes: 500 };
const errors = [];

for (const [locale, listing] of Object.entries(data.listings)) {
  for (const [field, limit] of Object.entries(limits)) {
    const value = listing[field];
    const length = [...(value || "")].length;
    if (!value) errors.push(`${locale}: missing ${field}`);
    if (length > limit) errors.push(`${locale}: ${field} ${length}/${limit}`);
  }
  if (!listing.fullDescription.includes("openVideo")) {
    errors.push(`${locale}: openVideo brand name missing from full description`);
  }
  if (/OVAPP|OPENVIDEO|ОПЕНВИДЕО/.test(listing.fullDescription)) {
    errors.push(`${locale}: unresolved brand placeholder in full description`);
  }
}

if (Object.keys(data.listings).length !== 86) {
  errors.push(`expected 86 Google Play locales, found ${Object.keys(data.listings).length}`);
}

const assetChecks = [
  data.assets.icon,
  data.assets.featureGraphic,
  ...data.assets.phoneScreenshots,
  ...Object.values(data.assets.localized || {}).flatMap((assets) => [
    assets.featureGraphic,
    ...(assets.phoneScreenshots || []),
  ]),
];
for (const relativePath of assetChecks) {
  try {
    await fs.access(path.join(root, relativePath));
  } catch {
    errors.push(`missing asset: ${relativePath}`);
  }
}

const statuses = Object.values(data.listings).reduce((result, listing) => {
  result[listing.translationStatus] = (result[listing.translationStatus] || 0) + 1;
  return result;
}, {});

console.log(`Locales: ${Object.keys(data.listings).length}`);
console.log(`Statuses: ${JSON.stringify(statuses)}`);
if (errors.length > 0) {
  console.error(errors.join("\n"));
  process.exit(1);
}
console.log("All listing fields and asset references passed validation.");
