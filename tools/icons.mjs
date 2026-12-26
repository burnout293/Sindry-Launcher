// Writes app/src/main/assets/icons from free icon libraries, as published on npm.
//
//   mkdir icons && cd icons
//   for p in lucide tabler ph mdi simple-icons; do npm pack @iconify-json/$p; done; npm pack simple-icons
//   (unpack each archive into a folder of its own: lucide/, tabler/, ph/, mdi/, simple-icons/, simple-icons-data/)
//   node tools/icons.mjs <that folder>
//
// One icon per line: "set:name", a tab, then its paths separated by "|". The first letter of a path
// says how it is painted: S stroke, F fill, E fill with the even-odd rule.
import fs from "node:fs"
import path from "node:path"
import { fileURLToPath } from "node:url"

const from = process.argv[2]
const to = path.join(path.dirname(fileURLToPath(import.meta.url)), "../app/src/main/assets/icons")
const read = (...p) => JSON.parse(fs.readFileSync(path.join(from, ...p), "utf8"))
const LONGEST = 6000

const n = (v) => String(+(+v).toFixed(3))
const ellipse = (cx, cy, rx, ry) => `M${n(cx - rx)} ${n(cy)}a${n(rx)} ${n(ry)} 0 1 0 ${n(2 * rx)} 0a${n(rx)} ${n(ry)} 0 1 0 ${n(-2 * rx)} 0z`

function shape(tag, a) {
    const v = (k) => +(a[k] ?? 0)
    if (tag === "path") return a.d
    if (tag === "circle") return ellipse(v("cx"), v("cy"), v("r"), v("r"))
    if (tag === "ellipse") return ellipse(v("cx"), v("cy"), v("rx"), v("ry"))
    if (tag === "rect") {
        const [x, y, w, h] = [v("x"), v("y"), v("width"), v("height")]
        const rx = Math.min(+(a.rx ?? a.ry ?? 0), w / 2), ry = Math.min(+(a.ry ?? a.rx ?? 0), h / 2)
        if (!rx || !ry) return `M${n(x)} ${n(y)}h${n(w)}v${n(h)}h${n(-w)}z`
        const arc = (dx, dy) => `a${n(rx)} ${n(ry)} 0 0 1 ${n(dx)} ${n(dy)}`
        return `M${n(x + rx)} ${n(y)}h${n(w - 2 * rx)}${arc(rx, ry)}v${n(h - 2 * ry)}${arc(-rx, ry)}h${n(2 * rx - w)}${arc(-rx, -ry)}v${n(2 * ry - h)}${arc(rx, -ry)}z`
    }
    return null
}

const COUNT = { m: 2, l: 2, h: 1, v: 1, c: 6, s: 4, q: 4, t: 2, a: 7, z: 0 }
/** Refuses what a simple reader of paths could misread, such as arc flags stuck to the next number. */
function sound(d) {
    if (!/^[Mm]/.test(d) || /[^\d\s,.eE+\-a-zA-Z]/.test(d)) return false
    return (d.match(/[a-df-zA-DF-Z][^a-df-zA-DF-Z]*/g) ?? []).every((part) => {
        const size = COUNT[part[0].toLowerCase()]
        const numbers = part.slice(1).match(/[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?/g) ?? []
        if (size === undefined) return false
        if (size === 0) return numbers.length === 0
        if (!numbers.length || numbers.length % size) return false
        return size !== 7 || numbers.every((x, i) => (i % 7 !== 3 && i % 7 !== 4) || x === "0" || x === "1")
    })
}

/**
 * The same path, whose moves are all absolute: after a closed shape, Android counts a relative move
 * from the last point drawn, not from where the shape began, and the rest is out of place.
 */
function anchored(d) {
    let x = 0, y = 0, startX = 0, startY = 0, closed = false, out = ""
    for (const part of d.match(/[a-df-zA-DF-Z][^a-df-zA-DF-Z]*/g)) {
        const letter = part[0], kind = letter.toLowerCase(), relative = letter === kind
        const v = (part.slice(1).match(/[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?/g) ?? []).map(Number)
        if (kind === "z") { out += "z"; x = startX; y = startY; closed = true; continue }
        if (kind === "m") {
            x = v[0] + (relative ? x : 0); y = v[1] + (relative ? y : 0)
            startX = x; startY = y; closed = false
            out += `M${n(x)} ${n(y)}`
            if (v.length > 2) out += (relative ? "l" : "L") + v.slice(2).map(n).join(" ")
            for (let i = 2; i < v.length; i += 2) { x = v[i] + (relative ? x : 0); y = v[i + 1] + (relative ? y : 0) }
            continue
        }
        if (closed) { out += `M${n(x)} ${n(y)}`; closed = false }
        out += part.trim()
        const size = COUNT[kind]
        for (let i = 0; i < v.length; i += size) {
            if (kind === "h") x = v[i] + (relative ? x : 0)
            else if (kind === "v") y = v[i] + (relative ? y : 0)
            else { x = v[i + size - 2] + (relative ? x : 0); y = v[i + size - 1] + (relative ? y : 0) }
        }
    }
    return out
}

/** The paths of an icon, or null when it uses something else than plain shapes in one colour. */
function convert(body) {
    const parts = []
    const stack = [{}]
    for (const [, close, tag, attributes, single] of body.matchAll(/<(\/?)([a-zA-Z]+)([^>]*?)(\/?)>/g)) {
        if (close) { stack.pop(); continue }
        const a = { ...stack.at(-1) }
        for (const [, k, v] of attributes.matchAll(/([a-zA-Z0-9-]+)="([^"]*)"/g)) a[k] = v
        if (a.transform || a.opacity || a["fill-opacity"] || a["stroke-opacity"]) return null
        if (tag === "g") { if (!single) stack.push(a); continue }
        const raw = shape(tag, a)
        if (raw == null || !sound(raw)) return null
        const d = anchored(raw)
        const stroke = a.stroke && a.stroke !== "none", fill = a.fill !== "none"
        if (fill) parts.push((a["fill-rule"] === "evenodd" ? "E" : "F") + d)
        if (stroke) parts.push("S" + d)
        if (!single) stack.push(a)
    }
    const all = parts.join("|")
    return parts.length && all.length <= LONGEST ? all : null
}

const groups = { brands: [], lines: [], solid: [] }
const own = new Set(read("simple-icons-data/package/data/simple-icons.json").filter((i) => i.license).map((i) => i.title))
const slugs = new Set()
const { titleToSlug } = await import(path.resolve(from, "simple-icons-data/package/sdk.mjs"))
read("simple-icons-data/package/data/simple-icons.json").forEach((i) => { if (own.has(i.title)) slugs.add(i.slug ?? titleToSlug(i.title)) })

function group(set, name) {
    if (set === "simple-icons") return "brands"
    if (set === "tabler" && name.startsWith("brand-")) return "brands"
    if (set === "mdi" || name.endsWith("-filled") || name.endsWith("-fill")) return "solid"
    return "lines"
}

for (const set of ["simple-icons", "lucide", "tabler", "ph", "mdi"]) {
    const { icons } = read(set, "package/icons.json")
    let left = 0
    for (const [name, icon] of Object.entries(icons)) {
        // Phosphor also comes in other thicknesses; its regular one is as thick as the icons of the launcher.
        if (icon.hidden || (set === "ph" && /-(bold|duotone|light|thin)$/.test(name))) continue
        // Logos under a licence of their own are left out: the others are CC0.
        if ((set === "simple-icons" && slugs.has(name)) || icon.width || icon.height) { left++; continue }
        const data = convert(icon.body)
        if (data) groups[group(set, name)].push([`${set}:${name}`, data]); else left++
    }
    console.log(set, "left out:", left)
}
fs.mkdirSync(to, { recursive: true })
for (const [name, list] of Object.entries(groups)) {
    fs.writeFileSync(path.join(to, name + ".txt"), list.map((l) => l.join("\t")).join("\n") + "\n")
    console.log(name, list.length)
}
