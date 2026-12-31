// Prints tricky.html, a page of things that parsers get wrong, and a scan without text.
import { chromium } from 'playwright-core';
const here = (name) => new URL(name, import.meta.url);
const browser = await chromium.launch({ executablePath: process.env.CHROME ?? '/usr/bin/google-chrome' });
const page = await browser.newPage();
await page.goto(here('tricky.html').href);
await page.pdf({ path: here('tricky.pdf').pathname, format: 'A4', margin: { top: '20mm', bottom: '20mm', left: '20mm', right: '20mm' } });
const picture = (await page.screenshot({ type: 'jpeg', quality: 30 })).toString('base64');
await page.setContent(`<img style="width:100%" src="data:image/jpeg;base64,${picture}">`);
await page.pdf({ path: here('scan.pdf').pathname, format: 'A4' });
await browser.close();
