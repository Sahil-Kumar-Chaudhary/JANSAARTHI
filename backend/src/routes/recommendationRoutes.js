const express = require('express');
const router = express.Router();
const recommendationController = require('../controllers/recommendationController');
const clarificationController = require('../controllers/clarificationController');
const authMiddleware = require('../middleware/authMiddleware');

router.post('/clarify/start', authMiddleware, clarificationController.startClarification);
router.post('/clarify/answer', authMiddleware, clarificationController.answerClarification);
router.post('/clarify/complete', authMiddleware, clarificationController.completeClarification);
router.get('/clarify/:sessionId', authMiddleware, clarificationController.getClarificationSession);

router.get('/', authMiddleware, recommendationController.getRecommendations);
router.post('/', authMiddleware, recommendationController.postRecommendations);

module.exports = router;
