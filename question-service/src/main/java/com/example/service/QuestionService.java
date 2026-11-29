package com.example.service;

import com.example.Repository.QuestionRepository;
import com.example.entity.Question;
import com.example.model.AnswerResponse;
import com.example.model.QuestionWrapper;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class QuestionService {

    private final QuestionRepository questionRepository;

    public QuestionService(QuestionRepository questionRepository) {
        this.questionRepository = questionRepository;
    }

    public List<Question> getAllQuestions() {
        try {
            return questionRepository.findAll();
        } catch (Exception e){
            e.printStackTrace();
        }
        return new ArrayList<>();
    }

    public List<Question> getQuestionsByCategory(String category) {
        return questionRepository.findByCategory(category);
    }

    public Question addQuestion(Question question) {
        return questionRepository.save(question);
    }

    public String deleteQuestion(int id){
        questionRepository.deleteById(id);
        return "Question Deleted";
    }

    public Question updateQuestion(Question question){
        Optional<Question> byId = questionRepository.findById(question.getId());

        if (byId.isPresent()){
            Question updatedQuestion = byId.get();
            updatedQuestion.setQuestionTitle(question.getQuestionTitle());
            updatedQuestion.setOption1(question.getOption1());
            updatedQuestion.setOption2(question.getOption2());
            updatedQuestion.setOption3(question.getOption3());
            updatedQuestion.setOption4(question.getOption4());
            updatedQuestion.setCategory(question.getCategory());
            updatedQuestion.setDifficultyLevel(question.getDifficultyLevel());
            updatedQuestion.setRightAnswer(question.getRightAnswer());
            return questionRepository.save(updatedQuestion);
        } else {
            return new Question();
        }
    }

    public List<Integer> getQuestionsForQuiz(String category, Integer numQ) {
        return questionRepository.findRandomQuestionByCategory(category,numQ);
    }

    public List<QuestionWrapper> getQuestionsFromId(List<Integer> questionIds) {
        return questionRepository.findAllById(questionIds).stream().map(
                q -> new QuestionWrapper(
                        q.getId(),
                        q.getQuestionTitle(),
                        q.getOption1(),
                        q.getOption2(),
                        q.getOption3(),
                        q.getOption4(),
                        q.getDifficultyLevel()
                )).toList();
    }

    public Integer getScore(List<AnswerResponse> responses) {

        List<Question> questions = questionRepository.findAllById(responses.stream().map(AnswerResponse::getId).toList());

        Map<Integer, String> correctAnswers = questions.stream().collect(Collectors.toMap(
                Question::getId,
                Question::getRightAnswer
        ));

        long count = responses.stream()
                .filter(response -> response.getAnswer() != null && response.getAnswer().equals(correctAnswers.get(response.getId())))
                .count();

        return (int) count;
    }
}
