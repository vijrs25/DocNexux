import unittest
from document_recognition import filename_hint,recognize_with_filename
from document_engine import classify
class FilenameTest(unittest.TestCase):
    def test_aliases(self):
        for filename,expected in [('drivingLicense.pdf','Driving Licence'),('Driving_Licence.pdf','Driving Licence'),('AadhaarCard.png','Aadhaar Card'),('adhar.pdf','Aadhaar Card'),('PAN_card.pdf','PAN Card'),('12thMarksheet.pdf','12th Marksheet')]:
            with self.subTest(filename=filename):
                r=recognize_with_filename('Name: Sample Person','Needs review',filename)
                self.assertEqual(r['documentType'],expected)
                self.assertEqual(r['priority'],'Review')
                self.assertIn('_Review.',r['suggestedName'])
    def test_false_positive(self):
        for f in ['panel.png','panorama.jpg','passport_pan.pdf','IMG001.pdf']:
            self.assertIsNone(filename_hint(f))
    def test_content(self):
        t='DRIVING LICENSE\nName: Sample Person\nDate of birth: 01/01/2000'
        self.assertEqual(classify(t)[0],'Identity')
        r=recognize_with_filename(t,'Identity','drivingLicense.pdf')
        self.assertEqual(r['documentType'],'Driving Licence')
        self.assertNotIn('reviewRequired',r)
    def test_conflict(self):
        r=recognize_with_filename('PASSPORT\nName: Sample Person','Identity','pan_card.pdf')
        self.assertEqual(r['documentType'],'Passport')
        self.assertEqual(r['priority'],'Review')
    def test_technical(self):
        r=recognize_with_filename('','Technical files','passport.xml')
        self.assertEqual(r['documentType'],'Technical file')
if __name__=='__main__':unittest.main()
