package com.example.service;

import com.example.entity.Quiz;
import com.example.feign.QuizInterface;
import com.example.model.AnswerResponse;
import com.example.model.QuestionWrapper;
import com.example.repository.QuizRepository;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class QuizService {

    private final QuizRepository quizRepository;
    private final QuizInterface quizInterface;

    public QuizService(QuizRepository quizRepository, QuizInterface quizInterface) {
        this.quizRepository = quizRepository;
        this.quizInterface = quizInterface;
    }

    public String createQuiz(String category, int numQ, String title) {

        List<Integer> questionIds = quizInterface.getQuestionsForQuiz(category, numQ).getBody();

        Quiz quiz = new Quiz();
        quiz.setTitle(title);
        quiz.setQuestionIds(questionIds);
        quizRepository.save(quiz);
        return "Success";
    }

    public List<QuestionWrapper> getQuizQuestions(Integer id) {
        Quiz quiz = quizRepository.findById(id).get();

        List<Integer> questionIds = quiz.getQuestionIds();

       return quizInterface.getQuestionsFromId(questionIds).getBody();

    }

    public Integer calculateResult(List<AnswerResponse> responses) {
        return quizInterface.getScore(responses).getBody();
    }
}
