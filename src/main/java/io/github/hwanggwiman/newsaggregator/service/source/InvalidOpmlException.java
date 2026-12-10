package io.github.hwanggwiman.newsaggregator.service.source;

/** OPML 가져오기: 파일이 OPML이 아니거나 이 서버가 받을 수 있는 범위(피드 수)를 넘음. 사용자가 파일을 고쳐야 한다. */
public class InvalidOpmlException extends RuntimeException {

    public InvalidOpmlException(String message) {
        super(message);
    }
}
