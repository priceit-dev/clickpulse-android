package kr.priceit.clickpulse;

import org.json.*;
import static kr.priceit.clickpulse.Failure.Reason.*;
import static kr.priceit.clickpulse.AuthTest.*;

public final class CommandTest {
    static Command parse(String s) throws Exception { return Command.parse(s,"시계"); }
    public static void main(String[] args) throws Exception {
        for (String pkg:new String[]{"com.android.settings","com.android.systemui","com.example.market",
                "com.bank.mobile","com.sec.android.app.samsungpay","com.unknown", "com.google.android.deskclock.fake"})
            check(!AgentRules.supported(pkg));
        check(AgentRules.supported("com.google.android.deskclock"));
        for (String title:new String[]{"확인","동의","보내기 12", "삭제 / 등록", "pay now", "주문", "승인하기",
                "구매하기 10,000원","계속","전송","회원가입 및 제출","구독 결제","ok","Confirm", "YES","SEND","발송"})
            check(AgentRules.finalButton(title,false));
        for (String s:new String[]{"검색","찾기","Search","1","=","+"}) check(!AgentRules.finalButton(s,false));
        for (String unsafe:new String[]{"이체해 줘","이걸 결제해 줘","삭제해 줘","발송해 줘","상품 등록해 줘","메시지 보내 줘",
                "검색하고 전송해 줘","로그인해 줘","인증번호 입력해 줘","계좌로 송금해 줘","submit"})
            expect(MANUAL,()->parse(unsafe));
        expect(UNSAFE,()->parse("http://bad.example 입력해 줘"));
        expect(UNSAFE,()->parse("사과\n채워 줘"));
        expect(UNSAFE,()->parse("다른 앱에서 알람 읽어 줘"));
        expect(FORMAT,()->parse("다른 앱 열어 줘"));
        expect(UNSAFE,()->parse("1/0 계산해 줘"));
        check(parse("시계 앱을 열어 줘").step.equals("open"));
        check(parse("시계에서 알람 읽어 줘").topic.equals("alarm"));
        check(parse("일정 읽어 줘").topic.equals("schedule"));
        expect(READ,()->parse("내일 일정 읽어 줘"));
        expect(READ,()->parse("오늘 일정 읽어 줘"));
        check(parse("현재 시간 읽어 줘").topic.equals("time"));
        check(Command.rowTopic("5:02 PM","","digital_clock").equals("time"));
        check(Command.rowTopic("Tue, Dec 22","","date_and_next_alarm").equals("date"));
        check(Command.rowTopic("Clock","","action_bar_title").isEmpty());
        check(Command.rowTopic("Timer","","tab_menu_timer").isEmpty());
        check(parse("시계에서 사과 검색해 줘").value.equals("사과"));
        check(parse("15 곱하기 3 계산해 줘").result()==45);
        check(parse("2 빼기 7 계산해 줘").result()==-5);
        check(parse("38 더하기 17 계산해 줘").result()==55);
        check(parse("열어 줘").value.isEmpty());
        for (String[] w:new String[][]{{"오늘 출고된다고 답장 써 줘","오늘 출고된다고"},{"내일 오전에 보내 드린다고 답글 써 줘","내일 오전에 보내 드린다고"},
                {"시계에서 품절이라 환불해 드린다고 답변 작성해 주세요","품절이라 환불해 드린다고"},{"파손된 사진 보내 달라고 답장을 써줘","파손된 사진 보내 달라고"},{"배송 지연 사과 답장 써 줘","배송 지연 사과"}})
            check(parse(w[0]).step.equals("write") && parse(w[0]).value.equals(w[1]));
        // What sellers say most. A 12-digit tracking number is not a phone number.
        for (String[] w:new String[][]{{"오늘 출고된다고 답장해 줘","오늘 출고된다고"},{"오늘 출고된다고 답장 좀 써 줘","오늘 출고된다고"},
                {"품절이라고 답변해 주세요","품절이라고"},{"송장번호 650123456789 로 출고됐다고 답장 써 줘","송장번호 650123456789 로 출고됐다고"},
                {"송장번호 6501-2345-6789 로 출고됐다고 답장 써 줘","송장번호 6501-2345-6789 로 출고됐다고"}})
            check(parse(w[0]).step.equals("write") && parse(w[0]).value.equals(w[1]));
        // A reply request that is not understood must never be typed into the customer's chat as it is.
        for (String s:new String[]{"답장해 줘","오늘 출고된다고 답장 정중하게 써 줘","답장 써 줘 오늘 출고된다고"}) expect(WRITE,()->parse(s));
        check(parse("답변 감사합니다 입력해 줘").value.equals("답변 감사합니다"));
        check(parse("1,234 더하기 5,678 계산해 줘").result()==6912);
        check(parse("129,000 곱하기 12 계산해 줘").result()==1548000);
        expect(UNSAFE,()->parse("1,2 더하기 3 계산해 줘"));
        // Inboxes and chats are full of these words. Only the name of a field or a button marks a locked screen.
        for (String s:new String[]{"[Web발신] 본인확인 인증번호 482913 을 입력해 주세요","입금하려는데 계좌번호 알려 주세요","결제하기 버튼이 안 눌려요","Your payment was received"})
            check(!AgentRules.lockedScreen(s,false));
        for (String s:new String[]{"결제하기","송금하기","본인인증","Checkout"}) check(AgentRules.lockedScreen(s,false));
        for (String s:new String[]{"인증번호 6자리","계좌번호 입력","카드 번호","verification_code","Password"}) check(AgentRules.lockedScreen(s,true));
        check(!AgentRules.lockedScreen("문자 메시지 compose_message_text",true));
        check(parse("안녕하세요 입력해 줘").step.equals("fill"));
        expect(MANUAL,()->parse("오늘 출고된다고 답장 보내 줘"));
        expect(WRITE,()->parse("답장 써 줘"));
        check(Command.reply(new JSONObject("{\"text\":\"안녕하세요, 고객님. 5일 안에 드세요.\"}"),"5일 안에 드시라고").endsWith("드세요."));
        for (String bad:new String[]{"{\"ask\":\"stop\"}","{\"text\":\"\"}","{\"text\":\"3일 안에 갑니다.\"}","{\"text\":\"https://example.com\"}",
                "{\"text\":\"a@example.com\"}","{\"text\":1}","{\"text\":\"네\",\"send\":true}","{\"text\":\""+"가".repeat(401)+"\"}"})
            expect(WRITE,()->Command.reply(new JSONObject(bad),"5일 안에 드시라고"));
        check(AgentRules.replyApp("com.samsung.android.messaging"));
        check(AgentRules.replyApp("com.google.android.apps.messaging"));
        check(!AgentRules.replyApp("com.google.android.gm"));
        check(!AgentRules.replyApp("fake.messaging"));
        for (String note:new String[]{"인증 번호 보내 달라고","카드 비밀번호 알려 달라고","010-0000-0000 연락","01000000000으로 연락","02-000-0000 연락","a@example.com","가".repeat(161)})
            expect(WRITE,()->parse(note+" 답장 써 줘"));
        for (String[] row:new String[][]{{"6,912 계산 결과","6912"},{"45,900 계산 결과","45900"},{"3×15","3*15"},{"−5","-5"},
                {"1,234 더하기 ","1234+"},{"1,234 더하기 5,678","1234+5678"},{"38 빼기 17","38-17"},
                {"마이너스 5 계산 결과","-5"},{"4 곱하기 3","4*3"},{"0","0"},{"1,234+5,678","1234+5678"},{"2−","2-"},{"",""}})
            check(AgentRules.formula(row[0]).equals(row[1]));
        for (String bad:new String[]{"1,2","6,912 계산 결과 2","임의 33","3.14","1/2","결제 100"})
            expect(READ,()->AgentRules.formula(bad));
        try (MockOpenAI server=new MockOpenAI(0)) {
            ChatGptAuth auth=new ChatGptAuth(new Memory(),server.w);
            login(auth);
            Command draft=Command.parse("메시지에서 오늘 출고된다고 답장 써 줘","메시지");
            for (String model:new String[]{"fast","large"}) {
                ResponsesBrain brain=new ResponsesBrain(auth,null,model);
                check(brain.write(draft.value).equals("오늘 출고합니다."));
                check(server.lastNote.equals("오늘 출고된다고"));
            }
            ResponsesBrain byok=new ResponsesBrain(auth,"test-byok","gpt-mock");
            check(byok.write("오늘 출고").equals("오늘 출고합니다."));
            server.mode="evil";
            expect(WRITE,()->byok.write("오늘 출고"));
            check(server.failed==null && server.requests==4);
        }
        System.out.println("CommandTest PASS checks="+checks);
    }
}
