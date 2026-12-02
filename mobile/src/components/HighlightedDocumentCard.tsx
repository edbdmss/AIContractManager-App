import React, { useEffect, useRef, useState } from "react";
import { ActivityIndicator, Text, View, Platform } from "react-native";
import { useAuth } from "../auth/AuthContext";
import { createHighlightedDocumentApi, type HighlightedDocument } from "../services/highlightedDocumentApi";
import { errorText } from "../services/http";
import { openPdf } from "../services/pdfViewer";
import { Button, Card, colors, styles } from "./ui";

export function HighlightedDocumentCard({ contractId }: { contractId: string }) {
  const { client } = useAuth();
  const [document, setDocument] = useState<HighlightedDocument | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [openError, setOpenError] = useState("");
  const [opening, setOpening] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const openingRef = useRef(false);
  useEffect(() => {
    let active = true;
    createHighlightedDocumentApi(client).latest(contractId)
      .then(value => { if (active) setDocument(value ?? null); })
      .catch(error => { if (active) setLoadError(errorText(error)); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [client, contractId, attempt]);

  const preview = async () => {
    if (!document || openingRef.current) return;
    openingRef.current = true;
    setOpening(true);
    setOpenError("");
    try {
      const bytes = await createHighlightedDocumentApi(client).download(contractId, document);
      await openPdf(bytes, document.analysisId);
    } catch (error) {
      setOpenError(errorText(error));
    } finally {
      openingRef.current = false;
      setOpening(false);
    }
  };

  return (
    <Card style={{ marginBottom: 18 }}>
      <Text style={styles.h3}>계약 원문</Text>
      {loading ? (
        <View style={{ flexDirection: "row", alignItems: "center", gap: 8, marginTop: 12 }}>
          <ActivityIndicator size="small" color={colors.accent} />
          <Text style={styles.muted}>분석 원문을 확인하고 있어요.</Text>
        </View>
      ) : loadError ? (
        <View style={{ gap: 12, marginTop: 12 }}>
          <Text accessibilityRole="alert" style={styles.error}>{loadError}</Text>
          <Button secondary label="원문 정보 다시 불러오기" onPress={() => {
            setLoading(true);
            setLoadError("");
            setOpenError("");
            setDocument(null);
            setAttempt(value => value + 1);
          }} />
        </View>
      ) : document ? (
        <View style={{ gap: 12, marginTop: 12 }}>
          <Text style={styles.muted}>{document.originalFilename}</Text>
          <Text style={styles.text}>
            {document.highlightCount > 0
              ? "AI가 검토가 필요한 조항을 표시한 PDF예요."
              : "표시된 위험조항이 없어요. AI 분석 원문을 확인할 수 있어요."}
          </Text>
          <Text style={styles.muted}>개인정보가 가려진 분석용 원문이에요.</Text>
          <Button secondary icon="doc" disabled={opening}
            label={opening ? "원문을 불러오는 중…" : "위험조항 표시 원문 보기"}
            onPress={() => void preview()} />
          {Platform.OS === "web" && <Text style={styles.muted}>PDF 파일을 다운로드해 확인할 수 있어요.</Text>}
          {!!openError && <Text accessibilityRole="alert" style={styles.error}>{openError}</Text>}
        </View>
      ) : (
        <Text style={[styles.muted, { marginTop: 12 }]}>아직 확인할 수 있는 분석 원문 PDF가 없어요.</Text>
      )}
    </Card>
  );
}
