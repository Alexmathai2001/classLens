package com.humaniti.classlens;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Controller
public class WebController {
    private final JobService jobs;

    public WebController(JobService jobs) { this.jobs = jobs; }

    @GetMapping("/")
    public String home() { return "index"; }

    @PostMapping("/assess")
    public String assess(@RequestParam(required = false) MultipartFile video,
                         @RequestParam(required = false) MultipartFile transcript,
                         @RequestParam(required = false) String url, Model model) throws Exception {
        try {
            return "redirect:/jobs/" + jobs.submit(video, transcript, url);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return "index";
        }
    }

    @GetMapping("/jobs/{id}")
    public String job(@PathVariable String id, Model model) {
        var j = jobs.get(id);
        if (j == null) return "redirect:/";
        model.addAttribute("job", j);
        return "job";
    }

    @GetMapping("/api/jobs/{id}")
    @ResponseBody
    public ResponseEntity<JobService.Job> api(@PathVariable String id) {
        var j = jobs.get(id);
        return j == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(j);
    }
}
