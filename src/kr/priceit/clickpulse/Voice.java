package kr.priceit.clickpulse;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.*;
import java.util.ArrayList;
import java.util.function.Consumer;

final class Voice implements RecognitionListener {
    private final Consumer<String> result, status;
    private SpeechRecognizer engine;
    Voice(Consumer<String> result,Consumer<String> status) {
        this.result=result; this.status=status;
    }
    void listen(Activity a) {
        close();
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(a)) {
            status.accept("이 기기에서 오프라인 음성 인식을 쓸 수 없어요. 글로 입력해 주세요.");
            return;
        }
        try {
            engine=SpeechRecognizer.createOnDeviceSpeechRecognizer(a);
            engine.setRecognitionListener(this);
            engine.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ko-KR")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1));
            status.accept("듣고 있어요. 한 가지 일을 말씀해 주세요.");
        } catch (Exception e) { onError(-1); }
    }
    void close() {
        if (engine!=null) { SpeechRecognizer old=engine; engine=null; old.destroy(); }
    }
    public void onResults(Bundle b) {
        if (engine==null) return;
        ArrayList<String> lines=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        close();
        if (lines==null || lines.isEmpty()) onError(-1);
        else result.accept(lines.get(0));
    }
    public void onError(int e) {
        close();
        status.accept("음성을 인식하지 못했어요. 한국어 오프라인 음성 팩을 확인하거나 글로 입력해 주세요.");
    }
    public void onReadyForSpeech(Bundle b) {}
    public void onBeginningOfSpeech() {}
    public void onRmsChanged(float v) {}
    public void onBufferReceived(byte[] b) {}
    public void onEndOfSpeech() {}
    public void onPartialResults(Bundle b) {}
    public void onEvent(int n,Bundle b) {}
}
