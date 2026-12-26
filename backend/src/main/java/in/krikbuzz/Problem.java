package in.krikbuzz;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;

class Problem extends RuntimeException {
    final int status;
    Problem(int status,String message) {
        super(message);
        this.status=status;
    }
    static String text(String value,int length) {
        if (value==null || value.isBlank() || value.length()>length)
            throw new Problem(422,"Enter a value of up to "+length+" characters.");
        return value.strip();
    }
}

@RestControllerAdvice
class ErrorResponses {
    @ExceptionHandler(Problem.class)
    ResponseEntity<?> handle(Problem p) {
        return ResponseEntity.status(p.status).body(Map.of("detail",p.getMessage()));
    }
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> conflict() {
        return ResponseEntity.status(409).body(Map.of("detail","Already registered or predicted."));
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("detail","Check your JSON fields."));
    }
}
