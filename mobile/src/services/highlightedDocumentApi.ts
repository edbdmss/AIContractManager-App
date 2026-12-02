import type { HttpClient } from "./http";

export interface HighlightedDocument {
  documentId: string;
  analysisId: string;
  originalFilename: string;
  highlightCount: number;
  downloadPath: string;
}

export function createHighlightedDocumentApi(client: HttpClient) {
  return {
    latest: (contractId: string) => client.request<HighlightedDocument | undefined>(
      `/contracts/${encodeURIComponent(contractId)}/highlighted-document`,
    ),
    download: (contractId: string, document: HighlightedDocument) => client.downloadPdf(
      `/contracts/${encodeURIComponent(contractId)}/highlighted-document/` +
      `${encodeURIComponent(document.documentId)}/${encodeURIComponent(document.analysisId)}/pdf`,
    ),
  };
}
