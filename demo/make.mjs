/*
 * Turns the invented documents of the prototype into real files: npm install && npm run make
 * The results are in files/ and in git, so nobody needs to run this to use the demo.
 * Chrome prints the PDFs. The parser is never tested on files that it could have written itself.
 */
import { mkdirSync, writeFileSync } from 'node:fs';
import { AlignmentType, Document, Footer, HeadingLevel, Packer, PageNumber, Paragraph, Table, TableCell, TableRow, TextRun, WidthType } from 'docx';
import { chromium } from 'playwright-core';
import { docs, replaced } from '../web/src/data/corpus.ts';

const out = new URL('files/', import.meta.url);
mkdirSync(out, { recursive: true });
const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;');

const looks = {
  manual: { font: 'Liberation Sans', size: 10, header: 'MV Skarven  ·  Technical Manual', css: 'h2{font-size:13pt;border-bottom:1.5pt solid #234;padding-bottom:3pt} h2,p{color:#123}' },
  policy: { font: 'Liberation Sans', size: 11, header: 'Halden Ferries', css: 'h2{font-size:15pt;color:#1c5b7a} td,th{border:.6pt solid #888}' },
  contract: { font: 'Liberation Serif', size: 11.5, header: 'Confidential', css: 'p{text-align:justify;hyphens:auto} h2{font-size:11.5pt}' },
  form: { font: 'Liberation Mono', size: 10, header: 'FORM 25-014', css: 'section{border:.8pt solid #444;padding:0 10pt 4pt;margin-bottom:12pt} h2{font-size:12pt}' },
  email: { font: 'Liberation Sans', size: 10.5, header: '', css: 'h2{font-size:12.5pt}' },
  pay: { font: 'Liberation Sans', size: 10.5, header: 'Not for distribution', css: 'h2{font-size:14pt} th{border-bottom:1pt solid #333}' },
};

const table = (rows) => `<table><tr>${rows[0].map((c) => `<th>${esc(c)}</th>`).join('')}</tr>${rows.slice(1).map((r) => `<tr>${r.map((c) => `<td>${esc(c)}</td>`).join('')}</tr>`).join('')}</table>`;
const html = (doc, look) => `<!doctype html><html lang="en"><title>${esc(doc.title)}</title><style>
  body{font:${look.size}pt/1.45 '${look.font}';margin:0} h1{font-size:22pt;line-height:1.2;margin:0 0 16pt} h2{margin:16pt 0 6pt} p{margin:0 0 8pt}
  .page+.page{break-before:page} table{border-collapse:collapse;margin:4pt 0 10pt} td,th{padding:4pt 26pt 4pt 6pt;text-align:left} ${look.css}</style>
  ${doc.pages.map((page, i) => `<div class="page">${i ? '' : `<h1>${esc(doc.title)}</h1>`}${page.map((s) => `<section><h2>${esc(s.heading)}</h2><p>${esc(s.text)}</p>${s.table ? table(s.table) : ''}</section>`).join('')}</div>`).join('')}</html>`;

const word = (doc) => Packer.toBuffer(new Document({
  creator: 'Cited RAG demo', title: doc.title,
  sections: [{
    footers: { default: new Footer({ children: [new Paragraph({ alignment: AlignmentType.CENTER, children: [new TextRun({ children: ['Page ', PageNumber.CURRENT] })] })] }) },
    children: doc.pages.flatMap((page, i) => [
      ...(i ? [] : [new Paragraph({ text: doc.title, heading: HeadingLevel.TITLE })]),
      ...page.flatMap((s, j) => [
        new Paragraph({ text: s.heading, heading: HeadingLevel.HEADING_1, pageBreakBefore: i > 0 && j === 0 }),
        new Paragraph({ text: s.text }),
        ...(s.table ? [new Table({ width: { size: 100, type: WidthType.PERCENTAGE }, rows: s.table.map((r, n) => new TableRow({ tableHeader: n === 0, children: r.map((c) => new TableCell({ children: [new Paragraph(c)] })) })) })] : []),
      ]),
    ]),
  }],
}));
const markdown = (doc) => `# ${doc.title}\n\n${doc.pages.flat().map((s) => `## ${s.heading}\n\n${s.text}\n${s.table ? `\n${s.table.map((r, i) => `| ${r.join(' | ')} |${i ? '' : `\n|${' --- |'.repeat(r.length)}`}`).join('\n')}\n` : ''}`).join('\n')}`;

const kinds = { handbook: 'docx', minutes: 'docx', yard: 'md' };
const access = {
  handbook: ['elin', 'staff'], policy: ['elin', 'staff'], incident: ['tomas', 'staff'], manual: ['tomas', 'crew', 'fleet'], email: ['tomas', 'crew', 'fleet'],
  charter: ['tomas', 'fleet', 'legal'], minutes: ['ruth', 'legal'], pay: ['elin', 'fleet', 'hr'], yard: ['anja', 'b-staff'], prices: ['anja', 'b-staff'], offers: ['anja', 'b-sales'],
};

const browser = await chromium.launch({ executablePath: process.env.CHROME ?? '/usr/bin/google-chrome' });
const page = await browser.newPage();
const list = [], written = {};
for (const doc of docs) {
  const kind = kinds[doc.id] ?? 'pdf';
  const files = [];
  for (const version of [...replaced.filter((r) => r.id === doc.id), doc]) {
    const name = `${doc.id}${doc.version > 1 ? `-v${version.version}` : ''}.${kind}`;
    files.push(name);
    written[name] = version.pages;
    if (kind === 'docx') writeFileSync(new URL(name, out), await word(version));
    else if (kind === 'md') writeFileSync(new URL(name, out), markdown(version));
    else {
      const look = looks[doc.face] ?? looks.email;
      await page.setContent(html(version, look));
      const small = 'font-size:8px;width:100%;padding:0 20mm;color:#555';
      await page.pdf({ path: new URL(name, out).pathname, format: 'A4', margin: { top: '24mm', bottom: '22mm', left: '20mm', right: '20mm' }, tagged: true,
        displayHeaderFooter: doc.pages.length > 1, headerTemplate: `<div style="${small}">${look.header}</div>`, footerTemplate: `<div style="${small};text-align:right">Page <span class="pageNumber"></span> of <span class="totalPages"></span></div>` });
    }
  }
  const [owner, ...groups] = access[doc.id];
  list.push({ id: doc.id, org: doc.org, title: doc.title, owner, groups, files });
}
await browser.close();
writeFileSync(new URL('documents.json', out), `${JSON.stringify(list, null, 2)}\n`);
// What was written, page by page. The tests compare it with what the parsers read.
writeFileSync(new URL('../written.json', out), `${JSON.stringify(written, (key, value) => (key === 'figure' ? undefined : value), 1)}\n`);
