/** "312 MB", "1,2 GB", "800 MB", "35 KB": the sizes of the exam storage indicator, with the decimal comma of es-EC. */
export function formatStorage(bytes: number): string {
  const units: [number, string][] = [
    [1024 ** 3, 'GB'],
    [1024 ** 2, 'MB'],
    [1024, 'KB'],
  ];
  for (const [size, unit] of units) {
    if (bytes >= size) {
      return `${(bytes / size).toLocaleString('es-EC', { maximumFractionDigits: 1 })} ${unit}`;
    }
  }
  return `${bytes} B`;
}
