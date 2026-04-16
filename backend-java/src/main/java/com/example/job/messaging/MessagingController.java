package com.example.job.messaging;

import com.example.job.dto.ConversationSummaryDto;
import com.example.job.dto.JobMessageDto;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Messaging")
public class MessagingController {

    private final MessagingService messagingService;

    public MessagingController(MessagingService messagingService) {
        this.messagingService = messagingService;
    }

    @GetMapping("/conversations")
    public List<ConversationSummaryDto> listConversations(@AuthenticationPrincipal UserPrincipal principal) {
        return messagingService.listMine(principal);
    }

    @GetMapping("/applications/{applicationId}/messages")
    public List<JobMessageDto> listMessages(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long applicationId,
            @RequestParam(required = false) Long afterId) {
        return messagingService.listMessages(principal, applicationId, afterId);
    }

    @PostMapping("/applications/{applicationId}/messages")
    public JobMessageDto send(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long applicationId,
            @RequestBody Map<String, String> body) {
        String text = body != null ? body.get("body") : null;
        return messagingService.sendMessage(principal, applicationId, text);
    }
}
