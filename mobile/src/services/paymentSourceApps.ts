import type { SourceApp } from "./paymentCaptureNative";

// Match installed app labels rather than showing every launcher app on the phone.
const subscriptionApps = /넷플릭스|netflix|유튜브|youtube|쿠팡|coupang|멜론|melon|지니뮤직|geniemusic|플로|flo$|벅스|bugs|스포티파이|spotify|애플뮤직|applemusic|티빙|tving|웨이브|wavve|왓챠|watcha|디즈니|disney|라프텔|laftel|밀리의서재|리디|ridi|윌라|클래스101|class101|네이버플러스|구글원|googleone|chatgpt|챗지피티|claude|퍼플렉시티|perplexity/;
const paymentApps = /국민카드|kbpay|신한카드|신한sol페이|신한플레이|shinhan|삼성카드|삼성페이|삼성월렛|samsungpay|samsungwallet|현대카드|hyundaicard|롯데카드|디지로카|하나카드|하나pay|우리카드|우리won카드|nhpay|농협카드|비씨카드|bccard|페이북|카카오페이|kakaopay|네이버페이|naverpay|토스|toss|페이코|payco|플레이스토어|play스토어|playstore/;

export function filterPaymentSourceApps(apps: SourceApp[]): SourceApp[] {
  return apps.filter(app => {
    if (app.packageName === "com.android.shell" || app.packageName === "com.aicontractmanager.paymenttest") return true;
    const label = app.label.toLowerCase().replace(/[\s·._-]/g, "");
    return subscriptionApps.test(label) || paymentApps.test(label);
  });
}
