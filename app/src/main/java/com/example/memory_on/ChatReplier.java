package com.example.memory_on;

import java.util.List;

// AI 답을 만드는 쪽의 계약임. 구현은 RelayChatReplier. 답은 callback으로 한 번만 돌려주고 실패는 화면에 보일 글의 string id만 줌.
// AI로 보내도 되는 것은 사용자가 친 질문과 replier가 만든 context뿐임. 비밀 메모는 보내지 않고 실제 이름은 호칭으로 바꾼 뒤에 보냄.
// recent(앞의 대화)는 RelayChatReplier가 서버에 보내지 않음.
public interface ChatReplier {

    interface Callback {
        void onSuccess(String replyText);

        void onFailure(int messageResId);
    }

    void reply(String userText, List<ChatMessage> recent, Callback callback);
}
