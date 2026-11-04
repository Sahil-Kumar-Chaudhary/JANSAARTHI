const express = require('express');
const router = express.Router();
const authMiddleware = require('../middleware/authMiddleware');
const savedSchemeController = require('../controllers/savedSchemeController');

router.use(authMiddleware);

router.get('/', savedSchemeController.getSavedSchemes);
router.post('/', savedSchemeController.saveScheme);
router.delete('/:schemeId', savedSchemeController.removeSavedScheme);

module.exports = router;
