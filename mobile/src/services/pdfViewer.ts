export async function openPdf(bytes: Uint8Array, analysisId: string): Promise<void> {
  // Load only on demand so an older development build can still open the detail screen.
  let fileSystem: typeof import("expo-file-system");
  try {
    fileSystem = await import("expo-file-system");
  } catch {
    throw new Error("PDF 보기 기능을 사용하려면 업데이트된 앱을 빌드·설치해 주세요.");
  }
  const { File, Directory, Paths } = fileSystem;
  const directory = new Directory(Paths.cache, "contract-previews");
  directory.create({ intermediates: true, idempotent: true });
  const file = new File(directory, `${encodeURIComponent(analysisId)}.pdf`);
  try {
    file.create({ overwrite: true });
    file.write(bytes);
    await file.preview({ mimeType: "application/pdf" });
  } catch {
    if (file.exists) file.delete();
    throw new Error("PDF를 열지 못했어요. PDF를 열 수 있는 앱이 설치되어 있는지 확인하고 다시 시도해 주세요.");
  }
}
