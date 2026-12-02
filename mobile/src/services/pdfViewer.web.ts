export async function openPdf(bytes: Uint8Array, analysisId: string): Promise<void> {
  const url = URL.createObjectURL(new Blob([new Uint8Array(bytes).buffer], { type: "application/pdf" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `highlighted-contract-${analysisId}.pdf`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  // Allow the browser to finish consuming the URL before releasing it.
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}
