import { getDocument, GlobalWorkerOptions, type PDFDocumentProxy } from 'pdfjs-dist';
import worker from 'pdfjs-dist/build/pdf.worker.min.mjs?worker&url';

GlobalWorkerOptions.workerSrc = worker;

/** Draws one page. Nothing in the file is run: no scripts, no forms, no links. */
export async function draw(pdf: PDFDocumentProxy, number: number, width: number, signal: AbortSignal): Promise<HTMLCanvasElement | null> {
  const page = await pdf.getPage(number);
  if (signal.aborted) return null;
  const viewport = page.getViewport({ scale: width / page.getViewport({ scale: 1 }).width });
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(viewport.width);
  canvas.height = Math.round(viewport.height);
  const task = page.render({ canvas, viewport });
  const stop = () => task.cancel();
  signal.addEventListener('abort', stop, { once: true });
  try { await task.promise; } catch (e) { if (signal.aborted) return null; throw e; } finally { signal.removeEventListener('abort', stop); }
  return canvas;
}

export const open = (data: ArrayBuffer): Promise<PDFDocumentProxy> => getDocument({ data: new Uint8Array(data) }).promise;
