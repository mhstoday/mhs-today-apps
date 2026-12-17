// Renders the tile preview the Pixel Watch app shows: node tools/tile-preview/render.js "$PWD/tools/tile-preview/tile.html" app/src/main/res/drawable-nodpi/tile_preview.png
// (Playwright; 192 dp at 2x, as on a Pixel Watch 2. Keep tile.html in step with SimpleTileService's layout.)
const { chromium } = require('playwright');
(async () => {
  const [html, out] = process.argv.slice(2);
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 192, height: 192 }, deviceScaleFactor: 2 });
  await p.goto('file://' + html);
  await p.evaluate(() => document.fonts.ready);
  await p.screenshot({ path: out, omitBackground: true });
  await b.close();
})();
